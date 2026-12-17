package com.ecclesiaflow.platform.security.jwt.events;

import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RestTokenMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private double count(String reason) {
        return registry.get(RestTokenMetrics.REJECTED_METRIC).tag("reason", reason).counter().count();
    }

    @Test
    @DisplayName("publishes every reason at zero, so the first refusal is seen by increase()")
    void zeroAtStart() {
        new RestTokenMetrics(registry);

        assertThat(registry.find(RestTokenMetrics.REJECTED_METRIC).counters())
                .hasSize(RestTokenRejection.values().length);
        for (RestTokenRejection reason : RestTokenRejection.values()) {
            assertThat(count(reason.label())).as(reason.label()).isZero();
        }
    }

    @Test
    @DisplayName("counts each refusal under its reason")
    void counts() {
        RestTokenMetrics metrics = new RestTokenMetrics(registry);

        metrics.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.SIGNATURE));
        metrics.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.SIGNATURE));
        metrics.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.NOT_YET_VALID));

        assertThat(count("signature")).isEqualTo(2);
        assertThat(count("not_yet_valid")).isEqualTo(1);
        assertThat(count("expired")).isZero();
    }

    @Test
    @DisplayName("without a registry counts nothing and never fails the refusal")
    void noRegistry() {
        RestTokenMetrics metrics = new RestTokenMetrics(null);

        assertThatCode(() -> metrics.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.OTHER)))
                .doesNotThrowAnyException();
    }
}
