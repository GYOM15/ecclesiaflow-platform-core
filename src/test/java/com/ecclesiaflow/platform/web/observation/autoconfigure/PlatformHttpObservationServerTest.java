package com.ecclesiaflow.platform.web.observation.autoconfigure;

import com.ecclesiaflow.platform.security.jwt.KeycloakJwtConverter;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Boots a module on a real server, through {@code @EnableAutoConfiguration} as a consuming service does, and reads
 * what Prometheus would scrape: only a real request crosses Spring Security's chain, which clears its holder before
 * the observation stops.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlatformHttpObservationServerTest {

    static final String SERIES = "http_server_requests_seconds";

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(ModuleController.class)
    static class ModuleApplication {

        @Bean
        JwtDecoder jwtDecoder() {
            return Tokens::decode;
        }

        @Bean
        SecurityFilterChain moduleSecurityFilterChain(HttpSecurity http, JwtDecoder decoder) throws Exception {
            return http
                    .csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(requests -> requests
                            .requestMatchers("/error").permitAll()
                            .requestMatchers("/members/me").hasAuthority("SCOPE_openid")
                            .anyRequest().authenticated())
                    .oauth2ResourceServer(server -> server.jwt(jwt -> jwt
                            .decoder(decoder)
                            .jwtAuthenticationConverter(new KeycloakJwtConverter())))
                    .build();
        }
    }

    @RestController
    static class ModuleController {

        @GetMapping("/members/me")
        String me() {
            return "me";
        }
    }

    static final class Tokens {

        private static final Map<String, Map<String, Object>> CLAIMS = Map.of(
                "web", Map.of("scope", "openid ef:surface:full", "azp", "ecclesiaflow-frontend"),
                "ios", Map.of("scope", "openid", "azp", "ecclesiaflow-mobile-ios"),
                "ios-without-scope", Map.of("scope", "profile", "azp", "ecclesiaflow-mobile-ios"),
                "android", Map.of("scope", "openid", "azp", "ecclesiaflow-mobile-android"),
                "backoffice", Map.of("scope", "openid ef:backoffice:act", "azp", "ecclesiaflow-backoffice",
                        "realm_access", Map.of("roles", List.of("SUPPORT"))),
                "stranger", Map.of("scope", "openid", "azp", "church-7f3a-owner@example.org"),
                "no-azp", Map.of("scope", "openid"));

        private Tokens() {
        }

        static Jwt decode(String token) {
            Map<String, Object> claims = CLAIMS.get(token);
            if (claims == null) {
                throw new BadJwtException("unknown test token");
            }
            Instant now = Instant.now();
            return Jwt.withTokenValue(token).header("alg", "none")
                    .subject("3f2c1d4e-0000-4000-8000-000000000001")
                    .issuedAt(now).expiresAt(now.plusSeconds(300))
                    .claims(all -> all.putAll(claims))
                    .build();
        }
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private ConfigurableApplicationContext context;

    @BeforeAll
    void start() throws Exception {
        context = new SpringApplicationBuilder(ModuleApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0", "spring.main.banner-mode=off",
                        "ecclesiaflow.contract.locations=classpath:contract/minimal-module.yaml")
                .run();
        assertThat(status("web")).isEqualTo(200);
        assertThat(status("ios")).isEqualTo(200);
        assertThat(status("android")).isEqualTo(200);
        assertThat(status("ios-without-scope")).isEqualTo(403);
        assertThat(status("backoffice")).isEqualTo(403);
        assertThat(status("stranger")).isEqualTo(200);
        assertThat(status("no-azp")).isEqualTo(200);
        assertThat(status("forged")).isEqualTo(401);
        assertThat(status(null)).isEqualTo(401);
    }

    @AfterAll
    void stop() {
        context.close();
    }

    private int status(String token) throws IOException, InterruptedException {
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/members/me"));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /** The labels of every scraped line of {@code name}, the value under the key {@code ""}. */
    private List<Map<String, String>> scraped(String name) {
        String scrape = context.getBean(PrometheusMeterRegistry.class).scrape();
        Pattern label = Pattern.compile("(\\w+)=\"([^\"]*)\"");
        return scrape.lines()
                .filter(line -> line.startsWith(name + "{"))
                .map(line -> {
                    Map<String, String> labels = new LinkedHashMap<>();
                    Matcher matcher = label.matcher(line.substring(0, line.lastIndexOf('}')));
                    while (matcher.find()) {
                        labels.put(matcher.group(1), matcher.group(2));
                    }
                    labels.put("", line.substring(line.lastIndexOf(' ') + 1));
                    return labels;
                })
                .toList();
    }

    private void assertCounted(String client, String status) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(scraped(SERIES + "_count"))
                .as("client=%s status=%s", client, status)
                .anySatisfy(line -> {
                    assertThat(line).containsEntry("client", client)
                            .containsEntry("status", status)
                            .containsEntry("method", "GET");
                    assertThat(Double.parseDouble(line.get(""))).isGreaterThanOrEqualTo(1);
                }));
    }

    @Test
    @DisplayName("names the application of each accepted token")
    void acceptedTokens() {
        assertCounted("web", "200");
        assertCounted("ios", "200");
        assertCounted("android", "200");
        assertThat(scraped(SERIES + "_count"))
                .filteredOn(line -> "200".equals(line.get("status")))
                .allSatisfy(line -> assertThat(line).containsEntry("uri", "/members/me"));
    }

    @Test
    @DisplayName("names the application of a token Spring Security's authorization refused")
    void refusedByTheChain() {
        assertCounted("ios", "403");
    }

    @Test
    @DisplayName("names the application of a token the operation's surface refused, after the chain")
    void refusedByTheSurface() {
        assertCounted("backoffice", "403");
    }

    @Test
    @DisplayName("reads other for an unknown client or a token without azp, never the client id")
    void unknownClients() {
        assertCounted("other", "200");
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(context
                .getBean(PrometheusMeterRegistry.class).scrape()).doesNotContain("church-7f3a-owner"));
    }

    @Test
    @DisplayName("reads none without a token or with one the module could not read")
    void noToken() {
        assertCounted("none", "401");
    }

    @Test
    @DisplayName("exports the six latency buckets and +Inf for each series, ready for histogram_quantile")
    void latencyBuckets() {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(scraped(SERIES + "_bucket"))
                .filteredOn(line -> "web".equals(line.get("client")) && "200".equals(line.get("status")))
                .extracting(line -> line.get("le"))
                .map(le -> "+Inf".equals(le) ? Double.POSITIVE_INFINITY : Double.parseDouble(le))
                .containsExactlyInAnyOrder(0.05, 0.1, 0.25, 0.5, 1.0, 2.5, Double.POSITIVE_INFINITY));
        assertThat(scraped(SERIES + "_bucket")).allSatisfy(line -> assertThat(line).containsKey("client"));
    }

    @Test
    @DisplayName("every http.server.requests series carries the tag, from the closed set only")
    void everySeriesCarriesTheTag() {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(scraped(SERIES + "_count"))
                .isNotEmpty()
                .allSatisfy(line -> assertThat(line.get("client"))
                        .isIn("web", "ios", "android", "backoffice", "other", "none")));
    }
}
