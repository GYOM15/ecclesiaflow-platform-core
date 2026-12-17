package com.ecclesiaflow.platform.ratelimit.autoconfigure;

import com.ecclesiaflow.platform.ratelimit.events.RateLimitMetrics;
import com.ecclesiaflow.platform.ratelimit.rule.RateLimitRuleRegistry;
import com.ecclesiaflow.platform.security.jwt.events.RestTokenMetrics;
import com.ecclesiaflow.platform.upload.events.UploadMetrics;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * The refusal counters, apart from the features that publish into them: auth refuses before any Redis limiter
 * exists, and a counter must read zero in a module that never refuses, not be absent. Without a registry bean
 * each counter is inert rather than missing, so nothing else changes.
 */
@AutoConfiguration
@ConditionalOnClass(name = "io.micrometer.core.instrument.MeterRegistry")
public class PlatformSecurityCountersAutoConfiguration {

    /** Exported to Prometheus as {@code ef_security_counters_info}, value 1. */
    static final String INFO_METRIC = "ef.security.counters.info";

    // A module predating the counters shows no series at all: without this, unmeasured reads like zero refusals.
    @Bean
    public MeterBinder securityCountersInfoMeterBinder() {
        return registry -> Gauge.builder(INFO_METRIC, () -> 1)
                .description("The module publishes the refusal counters")
                .register(registry);
    }

    @Bean
    @ConditionalOnMissingBean
    public RateLimitMetrics rateLimitMetrics(ObjectProvider<MeterRegistry> registry,
                                             ObjectProvider<RateLimitRuleRegistry> rules) {
        return new RateLimitMetrics(registry.getIfUnique(), rules.getIfUnique());
    }

    @Bean
    @ConditionalOnMissingBean
    public RestTokenMetrics restTokenMetrics(ObjectProvider<MeterRegistry> registry) {
        return new RestTokenMetrics(registry.getIfUnique());
    }

    @Bean
    @ConditionalOnMissingBean
    public UploadMetrics uploadMetrics(ObjectProvider<MeterRegistry> registry) {
        return new UploadMetrics(registry.getIfUnique());
    }
}
