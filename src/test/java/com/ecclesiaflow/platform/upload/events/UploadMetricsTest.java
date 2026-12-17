package com.ecclesiaflow.platform.upload.events;

import com.ecclesiaflow.platform.upload.UploadRejectedException.Reason;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class UploadMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private double count(String reason) {
        return registry.get(UploadMetrics.REJECTED_METRIC).tag("reason", reason).counter().count();
    }

    @Test
    @DisplayName("publishes every reason at zero, too_small included, so the first refusal is seen by increase()")
    void zeroAtStart() {
        new UploadMetrics(registry);

        assertThat(registry.find(UploadMetrics.REJECTED_METRIC).counters())
                .extracting(counter -> counter.getId().getTag("reason"))
                .containsExactlyInAnyOrder("unsupported_type", "too_large", "too_many_pixels", "unreadable",
                        "too_small");
        assertThat(registry.find(UploadMetrics.REJECTED_METRIC).counters()).extracting(Counter::count)
                .containsOnly(0.0);
    }

    @Test
    @DisplayName("counts each refusal under its reason")
    void counts() {
        UploadMetrics metrics = new UploadMetrics(registry);

        metrics.onRejected(new UploadEvents.Rejected(Reason.UNSUPPORTED_TYPE));
        metrics.onRejected(new UploadEvents.Rejected(Reason.UNSUPPORTED_TYPE));
        metrics.onRejected(new UploadEvents.Rejected(Reason.TOO_SMALL));

        assertThat(count("unsupported_type")).isEqualTo(2);
        assertThat(count("too_small")).isEqualTo(1);
        assertThat(count("too_large")).isZero();
    }

    @Test
    @DisplayName("without a registry counts nothing and never fails the refusal")
    void noRegistry() {
        UploadMetrics metrics = new UploadMetrics(null);

        assertThatCode(() -> metrics.onRejected(new UploadEvents.Rejected(Reason.TOO_LARGE)))
                .doesNotThrowAnyException();
    }
}
