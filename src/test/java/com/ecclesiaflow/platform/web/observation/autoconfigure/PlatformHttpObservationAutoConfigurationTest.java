package com.ecclesiaflow.platform.web.observation.autoconfigure;

import com.ecclesiaflow.platform.web.observation.RequestClientObservationFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformHttpObservationAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PlatformHttpObservationAutoConfiguration.class));

    @Test
    @DisplayName("is registered for Spring Boot to find")
    void registered() {
        List<String> candidates = ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader())
                .getCandidates();

        assertThat(candidates).contains(PlatformHttpObservationAutoConfiguration.class.getName());
    }

    @Test
    @DisplayName("is not loaded outside a servlet application")
    void notOutsideAServlet() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlatformHttpObservationAutoConfiguration.class))
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(RequestClientObservationFilter.class));
    }

    @Nested
    @DisplayName("client tag")
    class ClientTag {

        @Configuration(proxyBeanMethods = false)
        static class ModuleWithItsOwnFilter {

            static final RequestClientObservationFilter OWN = new RequestClientObservationFilter();

            @Bean
            RequestClientObservationFilter moduleClientFilter() {
                return OWN;
            }
        }

        @Test
        @DisplayName("is on by default, with no code in the module")
        void onByDefault() {
            runner.run(context -> assertThat(context).hasNotFailed()
                    .hasSingleBean(RequestClientObservationFilter.class));
        }

        @Test
        @DisplayName("stays on when the switch is set to true")
        void explicitlyOn() {
            runner.withPropertyValues("ecclesiaflow.platform.web.observation.client-tag.enabled=true")
                    .run(context -> assertThat(context).hasSingleBean(RequestClientObservationFilter.class));
        }

        @Test
        @DisplayName("can be switched off")
        void canBeSwitchedOff() {
            runner.withPropertyValues("ecclesiaflow.platform.web.observation.client-tag.enabled=false")
                    .run(context -> assertThat(context).hasNotFailed()
                            .doesNotHaveBean(RequestClientObservationFilter.class));
        }

        @Test
        @DisplayName("backs off for the module's own filter")
        void moduleFilterWins() {
            runner.withUserConfiguration(ModuleWithItsOwnFilter.class).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(RequestClientObservationFilter.class);
                assertThat(context.getBean(RequestClientObservationFilter.class)).isSameAs(ModuleWithItsOwnFilter.OWN);
            });
        }

        @Test
        @DisplayName("is not loaded without servlet observations, Spring Security's web layer or its access tokens")
        void needsItsClasses() {
            for (Class<?> missing : List.of(ServerRequestObservationContext.class,
                    RequestAttributeSecurityContextRepository.class, JwtAuthenticationToken.class)) {
                runner.withClassLoader(new FilteredClassLoader(missing)).run(context -> assertThat(context)
                        .as(missing.getSimpleName())
                        .hasNotFailed()
                        .doesNotHaveBean(RequestClientObservationFilter.class));
            }
        }
    }
}
