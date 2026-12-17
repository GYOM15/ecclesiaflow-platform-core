package com.ecclesiaflow.platform.security.reauth.gate;

import com.ecclesiaflow.platform.security.reauth.confirmation.PendingConfirmationIssuer;
import com.ecclesiaflow.platform.security.reauth.emailcode.web.EmailCodeConfirmation;
import com.ecclesiaflow.platform.security.reauth.policy.LinkedAccountProof;
import com.ecclesiaflow.platform.security.reauth.policy.RecentAuthPolicy;
import com.ecclesiaflow.platform.security.reauth.policy.RecentAuthRequired;
import com.ecclesiaflow.platform.security.reauth.signin.SignInMethodsClient;
import org.springframework.aop.PointcutAdvisor;
import org.springframework.aop.aspectj.AbstractAspectJAdvice;
import org.springframework.aop.framework.Advised;
import org.springframework.aop.framework.autoproxy.AutoProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Refuses to start a module in which a {@code RecentAuthRequired} method would run unchecked or could not answer:
 * no {@code SignInMethodsClient}, no {@code PendingConfirmationIssuer} for a gesture confirmed by link, no e-mail
 * code for a gesture confirmed by code or one its {@code ConfirmableGestures} and contract do not name, a method the
 * aspect does not intercept (private, static or final, annotated only on an interface, on a bean that is not
 * proxied, AOP turned off), or one that does not return a {@code ResponseEntity}, in which a 202 cannot be
 * answered. An unenforced sensitive gesture looks exactly like an enforced one until it is abused.
 */
public class RecentAuthVerifier implements SmartInitializingSingleton {

    private final ConfigurableListableBeanFactory beanFactory;

    public RecentAuthVerifier(ConfigurableListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<String> problems = new ArrayList<>();
        boolean annotated = false;
        boolean confirmedByLink = false;
        Set<String> confirmedByCode = new TreeSet<>();
        for (String name : beanFactory.getBeanNamesForType(Object.class, false, false)) {
            Class<?> type = AutoProxyUtils.determineTargetClass(beanFactory, name);
            if (type == null || !AnnotationUtils.isCandidateClass(type, RecentAuthRequired.class)) {
                continue;
            }
            Map<Method, RecentAuthRequired> methods = annotatedMethods(type);
            if (methods.isEmpty()) {
                continue;
            }
            annotated = true;
            Object bean = beanFactory.getBean(name);
            for (Map.Entry<Method, RecentAuthRequired> entry : methods.entrySet()) {
                problems.addAll(problemsOf(bean, type, entry.getKey(), entry.getValue()));
                if (entry.getValue().linkedAccounts() == LinkedAccountProof.SECOND_FACTOR_OR_EMAIL_CODE) {
                    confirmedByCode.add(entry.getValue().action());
                } else {
                    confirmedByLink = true;
                }
            }
        }
        if (annotated) {
            problems.addAll(missingCollaborators(confirmedByLink, confirmedByCode));
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("@RecentAuthRequired would not hold: " + String.join("; ", problems));
        }
    }

    // Skipped as Spring's own @EventListener scan skips it: a class whose method signatures do not resolve, a
    // lazy bean's typically, cannot be proxied either, so creating it fails before any gesture of it runs.
    private static Map<Method, RecentAuthRequired> annotatedMethods(Class<?> type) {
        try {
            return MethodIntrospector.selectMethods(type,
                    (MethodIntrospector.MetadataLookup<RecentAuthRequired>) method ->
                            AnnotatedElementUtils.findMergedAnnotation(method, RecentAuthRequired.class));
        } catch (IllegalStateException unresolvable) {
            return Map.of();
        }
    }

    private static List<String> problemsOf(Object bean, Class<?> type, Method method, RecentAuthRequired recentAuth) {
        String where = ClassUtils.getQualifiedMethodName(method, type);
        List<String> problems = new ArrayList<>();
        if (!ResponseEntity.class.isAssignableFrom(method.getReturnType())) {
            problems.add(where + " does not return a ResponseEntity, so it cannot answer 202");
        }
        if (!StringUtils.hasText(recentAuth.action())) {
            problems.add(where + " names no action for the confirmation");
        }
        if (recentAuth.maxAgeSeconds() <= 0) {
            problems.add(where + " allows a sign-in age of " + recentAuth.maxAgeSeconds() + " s");
        }
        if (!intercepted(bean, type, method)) {
            problems.add(where + " is not intercepted: it must be a public, non-final method annotated on the class"
                    + " of a proxied bean");
        }
        return problems;
    }

    private static boolean intercepted(Object bean, Class<?> type, Method method) {
        int modifiers = method.getModifiers();
        if (!(bean instanceof Advised advised) || Modifier.isPrivate(modifiers) || Modifier.isStatic(modifiers)
                || Modifier.isFinal(modifiers)) {
            return false;
        }
        if (AopUtils.isJdkDynamicProxy(bean) && !declaredOnProxiedInterface(advised, method)) {
            return false;
        }
        return Arrays.stream(advised.getAdvisors())
                .filter(PointcutAdvisor.class::isInstance)
                .map(PointcutAdvisor.class::cast)
                .filter(RecentAuthVerifier::isRecentAuthAdvice)
                .anyMatch(advisor -> advisor.getPointcut().getMethodMatcher().matches(method, type));
    }

    private static boolean declaredOnProxiedInterface(Advised advised, Method method) {
        return Arrays.stream(advised.getProxiedInterfaces())
                .anyMatch(proxied -> ClassUtils.hasMethod(proxied, method.getName(), method.getParameterTypes()));
    }

    private static boolean isRecentAuthAdvice(PointcutAdvisor advisor) {
        return advisor.getAdvice() instanceof AbstractAspectJAdvice advice
                && advice.getAspectJAdviceMethod().getDeclaringClass() == RecentAuthAspect.class;
    }

    private List<String> missingCollaborators(boolean confirmedByLink, Set<String> confirmedByCode) {
        List<String> missing = new ArrayList<>();
        // The policy exists only beside a SignInMethodsClient, which is what the module has to declare.
        if (beanFactory.getBeanNamesForType(RecentAuthPolicy.class, true, false).length == 0) {
            missing.add("no " + SignInMethodsClient.class.getSimpleName()
                    + " bean reads the account's sign-in methods");
        }
        if (confirmedByLink
                && beanFactory.getBeanNamesForType(PendingConfirmationIssuer.class, true, false).length == 0) {
            missing.add("no " + PendingConfirmationIssuer.class.getSimpleName()
                    + " bean holds the gestures of linked accounts");
        }
        if (!confirmedByCode.isEmpty()) {
            missing.addAll(missingEmailCode(confirmedByCode));
        }
        return missing;
    }

    // The confirmation exists only once the module enabled the code with its key, mailer and gestures.
    private List<String> missingEmailCode(Set<String> confirmedByCode) {
        EmailCodeConfirmation confirmation = beanFactory.getBeanProvider(EmailCodeConfirmation.class).getIfAvailable();
        if (confirmation == null) {
            return List.of("no e-mail code confirms " + String.join(", ", confirmedByCode)
                    + ": set ecclesiaflow.security.reauth.email-code.enabled=true with its key, an EmailCodeMailer "
                    + "and a ConfirmableGestures bean");
        }
        Set<String> unknown = new TreeSet<>(confirmedByCode);
        unknown.removeAll(confirmation.actions());
        return unknown.isEmpty() ? List.of() : List.of(String.join(", ", unknown) + " confirmed by e-mail code, but "
                + "named neither by ConfirmableGestures nor by an x-ef-reauth-linked operation of the contract");
    }
}
