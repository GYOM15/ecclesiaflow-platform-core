package com.ecclesiaflow.platform.upload.events;

import com.ecclesiaflow.platform.upload.UploadRejectedException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;

import java.util.Locale;

/** Refused uploads per reason: a burst of one reason is someone probing the sanitizers, not a clumsy member. */
public class UploadMetrics {

    /** Exported to Prometheus as {@code ef_upload_rejected_total}. */
    public static final String REJECTED_METRIC = "ef.upload.rejected";

    private final MeterRegistry registry;

    /** @param registry may be {@code null}: nothing is then counted. */
    public UploadMetrics(MeterRegistry registry) {
        this.registry = registry;
        if (registry == null) {
            return;
        }
        // Published at zero: increase() cannot see the first increment of a series that starts with it.
        for (UploadRejectedException.Reason reason : UploadRejectedException.Reason.values()) {
            counter(reason);
        }
    }

    @EventListener
    public void onRejected(UploadEvents.Rejected event) {
        if (registry != null) {
            counter(event.reason()).increment();
        }
    }

    private Counter counter(UploadRejectedException.Reason reason) {
        return Counter.builder(REJECTED_METRIC)
                .description("Uploads the sanitizers refused")
                .tag("reason", reason.name().toLowerCase(Locale.ROOT))
                .register(registry);
    }
}
