package com.ecclesiaflow.platform.security.autoconfigure;

import com.ecclesiaflow.platform.ratelimit.RateLimitRule;
import com.ecclesiaflow.platform.ratelimit.RateLimitRuleRegistry;
import com.ecclesiaflow.platform.ratelimit.events.RateLimitEvents;
import com.ecclesiaflow.platform.ratelimit.events.RateLimitMetrics;
import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;
import com.ecclesiaflow.platform.security.jwt.events.RestTokenEvents;
import com.ecclesiaflow.platform.security.jwt.events.RestTokenMetrics;
import com.ecclesiaflow.platform.upload.UploadRejectedException;
import com.ecclesiaflow.platform.upload.events.UploadEvents;
import com.ecclesiaflow.platform.upload.events.UploadMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformSecurityCountersAutoConfigurationTest {

    private static final RateLimitRuleRegistry RULES = () -> Map.of(
            "import", RateLimitRule.perChurch("import", 3, Duration.ofMinutes(1)));

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PlatformSecurityCountersAutoConfiguration.class))
            .withBean(MeterRegistry.class, SimpleMeterRegistry::new);

    @Test
    @DisplayName("is listed for auto-configuration, so a module gets the counters by bumping the library")
    void listed() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()))
                .contains(PlatformSecurityCountersAutoConfiguration.class.getName());
    }

    @Test
    @DisplayName("a rate-limit refusal published in the context is counted under its rule, the others at zero")
    void rateLimitRefusalsAreCounted() {
        runner.withBean(RateLimitRuleRegistry.class, () -> RULES).run(context -> {
            MeterRegistry meters = context.getBean(MeterRegistry.class);
            assertThat(meters.get(RateLimitMetrics.REFUSED_METRIC).tag("rule", "import").counter().count()).isZero();

            context.publishEvent(new RateLimitEvents.Refused("import"));

            assertThat(meters.get(RateLimitMetrics.REFUSED_METRIC).tag("rule", "import").counter().count())
                    .isEqualTo(1);
        });
    }

    @Test
    @DisplayName("a module without a rule registry still starts and counts the refusals it publishes")
    void noRuleRegistry() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(RateLimitMetrics.class);

            context.publishEvent(new RateLimitEvents.Refused("pre-auth"));

            assertThat(context.getBean(MeterRegistry.class).get(RateLimitMetrics.REFUSED_METRIC)
                    .tag("rule", "pre-auth").counter().count()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("every token reason is published at zero, and a rejection published in the context is counted")
    void tokenRejectionsAreCounted() {
        runner.run(context -> {
            MeterRegistry meters = context.getBean(MeterRegistry.class);
            assertThat(meters.find(RestTokenMetrics.REJECTED_METRIC).counters())
                    .hasSize(RestTokenRejection.values().length)
                    .allSatisfy(counter -> assertThat(counter.count()).isZero());

            context.publishEvent(new RestTokenEvents.Rejected(RestTokenRejection.UNKNOWN_KEY));

            assertThat(meters.get(RestTokenMetrics.REJECTED_METRIC).tag("reason", "unknown_key").counter().count())
                    .isEqualTo(1);
        });
    }

    @Test
    @DisplayName("every upload reason is published at zero, and a rejection published in the context is counted")
    void uploadRejectionsAreCounted() {
        runner.run(context -> {
            MeterRegistry meters = context.getBean(MeterRegistry.class);
            assertThat(meters.find(UploadMetrics.REJECTED_METRIC).counters())
                    .hasSize(UploadRejectedException.Reason.values().length)
                    .allSatisfy(counter -> assertThat(counter.count()).isZero());

            context.publishEvent(new UploadEvents.Rejected(UploadRejectedException.Reason.TOO_MANY_PIXELS));

            assertThat(meters.get(UploadMetrics.REJECTED_METRIC).tag("reason", "too_many_pixels").counter().count())
                    .isEqualTo(1);
        });
    }

    @Test
    @DisplayName("without a meter registry the counters are inert, and a refusal still goes through")
    void noMeterRegistry() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlatformSecurityCountersAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed()
                            .hasSingleBean(RateLimitMetrics.class)
                            .hasSingleBean(RestTokenMetrics.class)
                            .hasSingleBean(UploadMetrics.class);
                    context.publishEvent(new RateLimitEvents.Refused("import"));
                    context.publishEvent(new RestTokenEvents.Rejected(RestTokenRejection.EXPIRED));
                    context.publishEvent(new UploadEvents.Rejected(UploadRejectedException.Reason.TOO_SMALL));
                });
    }

    @Test
    @DisplayName("stays away from a module without Micrometer")
    void noMicrometer() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlatformSecurityCountersAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader(MeterRegistry.class))
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(RateLimitMetrics.class)
                        .doesNotHaveBean(RestTokenMetrics.class)
                        .doesNotHaveBean(UploadMetrics.class));
    }
}
