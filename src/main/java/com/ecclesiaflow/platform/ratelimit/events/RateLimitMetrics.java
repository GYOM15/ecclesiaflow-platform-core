package com.ecclesiaflow.platform.ratelimit.events;

import com.ecclesiaflow.platform.ratelimit.rule.RateLimitRule;
import com.ecclesiaflow.platform.ratelimit.rule.RateLimitRuleRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;

/**
 * Refusals of a full counter, per rule: a burst on one rule is a client or a script pushing past its limit. A
 * refusal because Redis is down is not counted here: it says nothing about the caller.
 */
public class RateLimitMetrics {

    /** Exported to Prometheus as {@code ef_rate_limit_refused_total}. */
    public static final String REFUSED_METRIC = "ef.rate.limit.refused";

    private final MeterRegistry registry;

    /**
     * @param registry may be {@code null}: nothing is then counted
     * @param rules    may be {@code null}: a module that limits outside the registry (auth's pre-auth filter) still
     *                 counts its refusals, each series born at its first one
     */
    public RateLimitMetrics(MeterRegistry registry, RateLimitRuleRegistry rules) {
        this.registry = registry;
        if (registry == null || rules == null) {
            return;
        }
        // Published at zero: increase() cannot see the first increment of a series that starts with it.
        for (RateLimitRule rule : rules.rules().values()) {
            counter(rule.name());
        }
    }

    @EventListener
    public void onRefused(RateLimitEvents.Refused event) {
        if (registry != null) {
            counter(event.ruleName()).increment();
        }
    }

    private Counter counter(String ruleName) {
        return Counter.builder(REFUSED_METRIC)
                .description("Calls refused because their rate-limit counter was full")
                .tag("rule", ruleName)
                .register(registry);
    }
}
