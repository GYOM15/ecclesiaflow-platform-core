package com.ecclesiaflow.platform.web.observation;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import org.springframework.core.Ordered;

import java.time.Duration;
import java.util.List;

/**
 * Gives {@code http.server.requests} a few fixed latency buckets, enough for Prometheus to compute a p95 per module
 * with {@code histogram_quantile}: seven series per tag combination, where a full histogram adds about seventy on
 * the Pi's single Prometheus.
 *
 * <p>Ordered before Spring Boot's property filter (order 0), so a module's
 * {@code management.metrics.distribution.slo.http.server.requests} replaces these boundaries.</p>
 */
public class ServerRequestsSloMeterFilter implements MeterFilter, Ordered {

    public static final String METER = "http.server.requests";

    // A healthy module answers within the first buckets and a degraded one shows in the last; past 2.5 s the pulse
    // needs no more than "over 2.5 s", which the +Inf bucket gives.
    public static final List<Duration> BOUNDARIES = List.of(
            Duration.ofMillis(50), Duration.ofMillis(100), Duration.ofMillis(250),
            Duration.ofMillis(500), Duration.ofSeconds(1), Duration.ofMillis(2500));

    static final int ORDER = -1;

    private static final DistributionStatisticConfig SLO = DistributionStatisticConfig.builder()
            .serviceLevelObjectives(BOUNDARIES.stream().mapToDouble(Duration::toNanos).toArray())
            .build();

    // A filter ordered earlier that already chose boundaries keeps them.
    @Override
    public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
        if (id.getType() != Meter.Type.TIMER || !METER.equals(id.getName())) {
            return config;
        }
        return config.merge(SLO);
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
