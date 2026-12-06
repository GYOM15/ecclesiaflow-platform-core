package com.ecclesiaflow.platform.web.observation;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ServerRequestsSloMeterFilterTest {

    private final ServerRequestsSloMeterFilter filter = new ServerRequestsSloMeterFilter();

    private static double[] bucketsOf(Timer timer) {
        return Arrays.stream(timer.takeSnapshot().histogramCounts())
                .mapToDouble(bucket -> bucket.bucket(TimeUnit.SECONDS))
                .toArray();
    }

    @Test
    @DisplayName("gives http.server.requests the six boundaries, from 50 ms to 2.5 s")
    void boundaries() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        meters.config().meterFilter(filter);

        Timer timer = Timer.builder("http.server.requests").tag("client", "web").register(meters);

        assertThat(bucketsOf(timer)).containsExactly(0.05, 0.1, 0.25, 0.5, 1.0, 2.5);
        assertThat(ServerRequestsSloMeterFilter.BOUNDARIES).hasSize(6);
    }

    @Test
    @DisplayName("counts each request in the buckets at or above its duration")
    void counts() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        meters.config().meterFilter(filter);
        Timer timer = Timer.builder("http.server.requests").register(meters);

        timer.record(Duration.ofMillis(30));
        timer.record(Duration.ofMillis(180));
        timer.record(Duration.ofSeconds(3));

        assertThat(timer.takeSnapshot().histogramCounts())
                .extracting(CountAtBucket::count)
                .containsExactly(1.0, 1.0, 2.0, 2.0, 2.0, 2.0);
        assertThat(timer.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("exports seven bucket series per tag combination, +Inf included")
    void prometheusSeries() {
        PrometheusMeterRegistry prometheus = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        prometheus.config().meterFilter(filter);
        Timer.builder("http.server.requests").tags("module", "church", "client", "ios").register(prometheus)
                .record(Duration.ofMillis(120));

        List<String> buckets = prometheus.scrape().lines()
                .filter(line -> line.startsWith("http_server_requests_seconds_bucket{"))
                .toList();

        Pattern le = Pattern.compile("[{,]le=\"([^\"]+)\"");
        assertThat(buckets).hasSize(7).allSatisfy(line -> assertThat(line).contains("client=\"ios\""));
        assertThat(buckets).map(line -> {
            Matcher matcher = le.matcher(line);
            assertThat(matcher.find()).isTrue();
            return matcher.group(1);
        }).containsExactly("0.05", "0.1", "0.25", "0.5", "1.0", "2.5", "+Inf");
    }

    @Test
    @DisplayName("leaves every other meter without buckets")
    void otherMeters() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        meters.config().meterFilter(filter);

        Timer other = Timer.builder("http.client.requests").register(meters);
        DistributionSummary summary = DistributionSummary.builder("http.server.requests").register(meters);

        assertThat(bucketsOf(other)).isEmpty();
        assertThat(summary.takeSnapshot().histogramCounts()).isEmpty();
    }

    @Test
    @DisplayName("keeps the boundaries a filter ordered earlier chose")
    void earlierChoiceWins() {
        MeterRegistry meters = new SimpleMeterRegistry();
        meters.config()
                .meterFilter(new MeterFilter() {
                    @Override
                    public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                        return DistributionStatisticConfig.builder()
                                .serviceLevelObjectives(Duration.ofMillis(300).toNanos())
                                .build()
                                .merge(config);
                    }
                })
                .meterFilter(filter);

        Timer timer = Timer.builder("http.server.requests").register(meters);

        assertThat(bucketsOf(timer)).containsExactly(0.3);
    }

    @Test
    @DisplayName("runs before Spring Boot's property filter, ordered 0")
    void orderedBeforeTheProperties() {
        assertThat(filter.getOrder()).isNegative();
    }
}
