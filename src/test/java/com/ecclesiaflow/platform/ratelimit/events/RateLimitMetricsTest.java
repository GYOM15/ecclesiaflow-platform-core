package com.ecclesiaflow.platform.ratelimit.events;

import com.ecclesiaflow.platform.ratelimit.rule.RateLimitRule;
import com.ecclesiaflow.platform.ratelimit.rule.RateLimitRuleRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RateLimitMetricsTest {

    private static final RateLimitRuleRegistry RULES = () -> Map.of(
            "import", RateLimitRule.perChurch("import", 3, Duration.ofMinutes(1)),
            "export", RateLimitRule.perUser("export", 10, Duration.ofHours(1)).failClosed());

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private double count(String rule) {
        return registry.get(RateLimitMetrics.REFUSED_METRIC).tag("rule", rule).counter().count();
    }

    @Test
    @DisplayName("publishes every rule of the registry at zero, so the first refusal is seen by increase()")
    void zeroAtStart() {
        new RateLimitMetrics(registry, RULES);

        assertThat(registry.find(RateLimitMetrics.REFUSED_METRIC).counters()).hasSize(2);
        assertThat(count("import")).isZero();
        assertThat(count("export")).isZero();
    }

    @Test
    @DisplayName("counts each refusal under its rule")
    void counts() {
        RateLimitMetrics metrics = new RateLimitMetrics(registry, RULES);

        metrics.onRefused(new RateLimitEvents.Refused("import"));
        metrics.onRefused(new RateLimitEvents.Refused("import"));

        assertThat(count("import")).isEqualTo(2);
        assertThat(count("export")).isZero();
    }

    @Test
    @DisplayName("without a rule registry nothing is published at start, and a refusal still counts")
    void noRuleRegistry() {
        RateLimitMetrics metrics = new RateLimitMetrics(registry, null);

        assertThat(registry.find(RateLimitMetrics.REFUSED_METRIC).counters()).isEmpty();

        metrics.onRefused(new RateLimitEvents.Refused("pre-auth"));

        assertThat(count("pre-auth")).isEqualTo(1);
    }

    @Test
    @DisplayName("without a meter registry counts nothing and never fails the refusal")
    void noMeterRegistry() {
        RateLimitMetrics metrics = new RateLimitMetrics(null, RULES);

        assertThatCode(() -> metrics.onRefused(new RateLimitEvents.Refused("import"))).doesNotThrowAnyException();
    }
}
