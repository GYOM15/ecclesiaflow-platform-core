package com.ecclesiaflow.platform.security.jwt.events;

import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;

/**
 * Refused REST tokens per reason: {@code signature} is the one that means a forgery, a kid the realm publishes on a
 * signature it never made; expired tokens and key-set outages are the ordinary rest.
 */
public class RestTokenMetrics {

    /** Exported to Prometheus as {@code ef_rest_token_rejected_total}. */
    public static final String REJECTED_METRIC = "ef.rest.token.rejected";

    private final MeterRegistry registry;

    /** @param registry may be {@code null}: nothing is then counted. */
    public RestTokenMetrics(MeterRegistry registry) {
        this.registry = registry;
        if (registry == null) {
            return;
        }
        // Published at zero: increase() cannot see the first increment of a series that starts with it.
        for (RestTokenRejection reason : RestTokenRejection.values()) {
            counter(reason);
        }
    }

    @EventListener
    public void onRejected(RestTokenEvents.Rejected event) {
        if (registry != null) {
            counter(event.reason()).increment();
        }
    }

    private Counter counter(RestTokenRejection reason) {
        return Counter.builder(REJECTED_METRIC)
                .description("Bearer tokens the REST plane refused")
                .tag("reason", reason.label())
                .register(registry);
    }
}
