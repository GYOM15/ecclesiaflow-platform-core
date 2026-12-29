package com.ecclesiaflow.platform.web.observation.autoconfigure;

import com.ecclesiaflow.platform.web.observation.RequestClientObservationFilter;
import com.ecclesiaflow.platform.web.observation.ServerRequestsSloMeterFilter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration;
import org.springframework.boot.micrometer.metrics.autoconfigure.export.simple.SimpleMetricsExportAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.assertj.AssertableWebApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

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

    @Nested
    @DisplayName("latency buckets")
    class Histogram {

        @Configuration(proxyBeanMethods = false)
        static class ModuleWithItsOwnBuckets {

            static final ServerRequestsSloMeterFilter OWN = new ServerRequestsSloMeterFilter();

            @Bean
            ServerRequestsSloMeterFilter moduleBuckets() {
                return OWN;
            }
        }

        private final WebApplicationContextRunner metrics = runner.withConfiguration(AutoConfigurations.of(
                MetricsAutoConfiguration.class, SimpleMetricsExportAutoConfiguration.class));

        private double[] bucketsOf(AssertableWebApplicationContext context) {
            Timer timer = Timer.builder("http.server.requests").register(context.getBean(MeterRegistry.class));
            return Arrays.stream(timer.takeSnapshot().histogramCounts())
                    .mapToDouble(bucket -> bucket.bucket(TimeUnit.SECONDS))
                    .toArray();
        }

        @Test
        @DisplayName("are on by default, from 50 ms to 2.5 s")
        void onByDefault() {
            metrics.run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(ServerRequestsSloMeterFilter.class);
                assertThat(bucketsOf(context)).containsExactly(0.05, 0.1, 0.25, 0.5, 1.0, 2.5);
            });
        }

        @Test
        @DisplayName("give way to the boundaries a module sets in Spring Boot's own property")
        void modulePropertyWins() {
            metrics.withPropertyValues("management.metrics.distribution.slo.http.server.requests=100ms,1s")
                    .run(context -> assertThat(bucketsOf(context)).containsExactly(0.1, 1.0));
        }

        @Test
        @DisplayName("can be switched off")
        void canBeSwitchedOff() {
            metrics.withPropertyValues("ecclesiaflow.platform.web.observation.latency-buckets.enabled=false")
                    .run(context -> {
                        assertThat(context).hasNotFailed().doesNotHaveBean(ServerRequestsSloMeterFilter.class);
                        assertThat(bucketsOf(context)).isEmpty();
                    });
        }

        @Test
        @DisplayName("stay on when the switch is set to true")
        void explicitlyOn() {
            runner.withPropertyValues("ecclesiaflow.platform.web.observation.latency-buckets.enabled=true")
                    .run(context -> assertThat(context).hasSingleBean(ServerRequestsSloMeterFilter.class));
        }

        @Test
        @DisplayName("back off for the module's own filter")
        void moduleFilterWins() {
            runner.withUserConfiguration(ModuleWithItsOwnBuckets.class).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(ServerRequestsSloMeterFilter.class);
                assertThat(context.getBean(ServerRequestsSloMeterFilter.class))
                        .isSameAs(ModuleWithItsOwnBuckets.OWN);
            });
        }

        @Test
        @DisplayName("stay on when the client tag is switched off")
        void independentOfTheTag() {
            runner.withPropertyValues("ecclesiaflow.platform.web.observation.client-tag.enabled=false")
                    .run(context -> assertThat(context).hasSingleBean(ServerRequestsSloMeterFilter.class));
        }

        @Test
        @DisplayName("are not loaded without Micrometer")
        void needMicrometer() {
            runner.withClassLoader(new FilteredClassLoader(MeterFilter.class))
                    .run(context -> assertThat(context).hasNotFailed()
                            .doesNotHaveBean(ServerRequestsSloMeterFilter.class));
        }
    }
}
