package com.ecclesiaflow.platform.security.jwt.autoconfigure;

import com.ecclesiaflow.platform.ratelimit.autoconfigure.PlatformSecurityCountersAutoConfiguration;
import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;
import com.ecclesiaflow.platform.security.jwt.events.RestTokenEvents;
import com.ecclesiaflow.platform.security.jwt.events.RestTokenMetrics;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import com.ecclesiaflow.platform.security.jwks.events.JwksEventListener;
import com.ecclesiaflow.platform.security.jwt.RestJwtProperties;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import org.springframework.context.event.EventListener;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformRestJwtDecoderAutoConfigurationTest {

    private static final String ISSUER = "https://kc.example/realms/ecclesiaflow";
    private static final String FORGED_ISSUER = "https://evil.example/realms/forged";

    @Nested
    @DisplayName("the token validator")
    class Validator {

        private boolean accepts(String expectedAudience, Jwt jwt) {
            OAuth2TokenValidator<Jwt> validator =
                    PlatformRestJwtDecoderAutoConfiguration.restTokenValidator(ISSUER, expectedAudience);
            return !validator.validate(jwt).hasErrors();
        }

        @Test
        @DisplayName("the default audience accepts what the modules accepted before")
        void defaultAudience() {
            assertThat(accepts("ecclesiaflow-internal", jwt(ISSUER, List.of("account", "ecclesiaflow-internal"))))
                    .isTrue();
        }

        @Test
        @DisplayName("once set to ecclesiaflow-app, a token carrying only ecclesiaflow-internal is refused")
        void endStateAudience() {
            assertThat(accepts("ecclesiaflow-app", jwt(ISSUER, List.of("account", "ecclesiaflow-internal")))).isFalse();
            assertThat(accepts("ecclesiaflow-app", jwt(ISSUER, List.of("account", "ecclesiaflow-app")))).isTrue();
        }

        @Test
        @DisplayName("another issuer is refused whatever the audience")
        void otherIssuer() {
            assertThat(accepts("ecclesiaflow-internal", jwt(FORGED_ISSUER, List.of("ecclesiaflow-internal")))).isFalse();
        }

        @Test
        @DisplayName("a token with no audience claim is refused")
        void noAudienceClaim() {
            assertThat(accepts("ecclesiaflow-internal", jwt(ISSUER, null))).isFalse();
        }

        @Test
        @DisplayName("a blank or unset audience skips only the audience check, never the issuer")
        void blankAudience() {
            assertThat(accepts("", jwt(ISSUER, null))).isTrue();
            assertThat(accepts("", jwt(FORGED_ISSUER, null))).isFalse();
            assertThat(accepts(null, jwt(ISSUER, null))).isTrue();
            assertThat(accepts(null, jwt(FORGED_ISSUER, null))).isFalse();
        }

        @Test
        @DisplayName("the refusal names the expected audience, never the token's own")
        void refusalDescription() {
            OAuth2TokenValidator<Jwt> validator =
                    PlatformRestJwtDecoderAutoConfiguration.restTokenValidator(ISSUER, "ecclesiaflow-app");

            assertThat(validator.validate(jwt(ISSUER, List.of("realm-management"))).getErrors())
                    .singleElement()
                    .satisfies(error -> {
                        assertThat(error.getErrorCode()).isEqualTo("invalid_token");
                        assertThat(error.getDescription())
                                .isEqualTo("The required audience ecclesiaflow-app is missing")
                                .doesNotContain("realm-management");
                    });
        }

        private static Jwt jwt(String issuer, List<String> audience) {
            Jwt.Builder builder = Jwt.withTokenValue("token")
                    .header("alg", "RS256")
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .issuer(issuer)
                    .claim("azp", "ecclesiaflow-frontend");
            if (audience != null) {
                builder.audience(audience);
            }
            return builder.build();
        }
    }

    @Nested
    @DisplayName("the decoder bean")
    class DecoderBean {

        private static RSAKey signingKey;
        private static MockWebServer keycloak;

        private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(PlatformRestJwtDecoderAutoConfiguration.class))
                .withPropertyValues(
                        "spring.security.oauth2.resourceserver.jwt.issuer-uri=" + ISSUER,
                        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + keycloak.url("/certs"));

        @BeforeAll
        static void startKeycloak() throws JOSEException, IOException {
            signingKey = new RSAKeyGenerator(2048).keyID("rest-key").generate();
            keycloak = new MockWebServer();
            String jwks = new JWKSet(signingKey.toPublicJWK()).toString();
            keycloak.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                @Override
                public MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody(jwks);
                }
            });
            keycloak.start();
        }

        @AfterAll
        static void stopKeycloak() throws IOException {
            keycloak.shutdown();
        }

        @Test
        @DisplayName("is published as restJwtDecoder, and requires ecclesiaflow-internal by default")
        void defaultDecoder() {
            runner.run(context -> {
                assertThat(context).hasSingleBean(JwtDecoder.class).hasBean("restJwtDecoder");
                JwtDecoder decoder = context.getBean(JwtDecoder.class);

                assertThat(decoder.decode(signed(ISSUER, List.of("account", "ecclesiaflow-internal"))).getSubject())
                        .isEqualTo("member-sub");
                assertThatThrownBy(() -> decoder.decode(signed(ISSUER, List.of("account"))))
                        .isInstanceOf(JwtValidationException.class)
                        .hasMessageContaining("The required audience ecclesiaflow-internal is missing");
                assertThatThrownBy(() -> decoder.decode(signed(FORGED_ISSUER, List.of("ecclesiaflow-internal"))))
                        .isInstanceOf(JwtValidationException.class);
            });
        }

        @Test
        @DisplayName("requires the audience the module configures")
        void configuredAudience() {
            runner.withPropertyValues("ecclesiaflow.rest.jwt.audience=ecclesiaflow-app").run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);

                assertThat(decoder.decode(signed(ISSUER, List.of("ecclesiaflow-app"))).getSubject())
                        .isEqualTo("member-sub");
                assertThatThrownBy(() -> decoder.decode(signed(ISSUER, List.of("ecclesiaflow-internal"))))
                        .isInstanceOf(JwtValidationException.class);
            });
        }

        @Test
        @DisplayName("a blank audience still pins the issuer")
        void blankAudience() {
            runner.withPropertyValues("ecclesiaflow.rest.jwt.audience=").run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);

                assertThat(decoder.decode(signed(ISSUER, List.of("account"))).getSubject()).isEqualTo("member-sub");
                assertThatThrownBy(() -> decoder.decode(signed(FORGED_ISSUER, List.of("account"))))
                        .isInstanceOf(JwtValidationException.class);
            });
        }

        @Test
        @DisplayName("a module's own decoder takes precedence")
        void moduleDecoderWins() {
            JwtDecoder own = NimbusJwtDecoder.withJwkSetUri("https://kc.example/certs").build();

            runner.withBean("restJwtDecoder", JwtDecoder.class, () -> own)
                    .run(context -> assertThat(context.getBean(JwtDecoder.class)).isSameAs(own));
        }

        @Test
        @DisplayName("turned off, it leaves the decoder to Spring Boot")
        void disabled() {
            runner.withPropertyValues("ecclesiaflow.rest.jwt.enabled=false")
                    .run(context -> assertThat(context).doesNotHaveBean(JwtDecoder.class));
        }

        @Test
        @DisplayName("stays away from a module that is not a resource server")
        void noJwkSetUri() {
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(PlatformRestJwtDecoderAutoConfiguration.class))
                    .run(context -> assertThat(context).doesNotHaveBean(JwtDecoder.class));
        }

        @Test
        @DisplayName("refuses to start without an issuer to pin")
        void missingIssuer() {
            new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(PlatformRestJwtDecoderAutoConfiguration.class))
                    .withPropertyValues("spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + keycloak.url("/certs"))
                    .run(context -> assertThat(context).getFailure()
                            .rootCause()
                            .hasMessageContaining("spring.security.oauth2.resourceserver.jwt.issuer-uri"));
        }

        @Test
        @DisplayName("Spring Boot's own decoder backs off in its favour, and takes over when it is turned off")
        void bootDecoderBacksOff() {
            WebApplicationContextRunner withBoot = runner.withConfiguration(AutoConfigurations.of(
                    SecurityAutoConfiguration.class, OAuth2ResourceServerAutoConfiguration.class));

            withBoot.run(context -> {
                assertThat(context).hasSingleBean(JwtDecoder.class).hasBean("restJwtDecoder");
                assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(signed(ISSUER, List.of("account"))))
                        .isInstanceOf(JwtValidationException.class);
            });
            withBoot.withPropertyValues("ecclesiaflow.rest.jwt.enabled=false").run(context -> {
                assertThat(context).hasSingleBean(JwtDecoder.class).doesNotHaveBean("restJwtDecoder");
                assertThat(context.getBean(JwtDecoder.class).decode(signed(ISSUER, List.of("account"))).getSubject())
                        .isEqualTo("member-sub");
            });
        }

        private static String signed(String issuer, List<String> audience) throws JOSEException {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .audience(audience)
                    .subject("member-sub")
                    .issueTime(new Date())
                    .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("rest-key").build(), claims);
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        }
    }

    @Nested
    @DisplayName("the key set behind the decoder")
    class KeySet {

        private static RSAKey keyA;
        private static RSAKey keyB;

        private final AtomicReference<MockResponse> answer = new AtomicReference<>();
        private MockWebServer keycloak;

        @BeforeAll
        static void generateKeys() throws JOSEException {
            keyA = new RSAKeyGenerator(2048).keyID("key-a").generate();
            keyB = new RSAKeyGenerator(2048).keyID("key-b").generate();
        }

        @BeforeEach
        void startKeycloak() throws IOException {
            keycloak = new MockWebServer();
            keycloak.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    return answer.get();
                }
            });
            keycloak.start();
        }

        @AfterEach
        void stopKeycloak() throws IOException {
            keycloak.shutdown();
        }

        // Intervals of a millisecond stand in for the five minutes of production: past them, a reload is due.
        private WebApplicationContextRunner runner() {
            return new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(PlatformRestJwtDecoderAutoConfiguration.class))
                    .withPropertyValues(
                            "spring.security.oauth2.resourceserver.jwt.issuer-uri=" + ISSUER,
                            "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + keycloak.url("/certs"),
                            "ecclesiaflow.rest.jwt.jwks.refresh-interval=1ms",
                            "ecclesiaflow.rest.jwt.jwks.min-reload-interval=1ms");
        }

        private void serve(RSAKey... keys) {
            List<com.nimbusds.jose.jwk.JWK> published = List.of(keys);
            answer.set(new MockResponse().setHeader("Content-Type", "application/json")
                    .setBody(new JWKSet(published).toPublicJWKSet().toString()));
        }

        @Test
        @DisplayName("keeps decoding a known kid when the endpoint fails after a first load")
        void endpointFailing() {
            serve(keyA);
            runner().run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);
                String token = signed(keyA);
                assertThat(decoder.decode(token).getSubject()).isEqualTo("member-sub");

                answer.set(new MockResponse().setResponseCode(503));
                Thread.sleep(20);

                assertThat(decoder.decode(token).getSubject()).isEqualTo("member-sub");
                assertThat(keycloak.getRequestCount()).isEqualTo(2);
            });
        }

        @Test
        @DisplayName("keeps decoding a known kid when Keycloak cannot be reached at all")
        void keycloakUnreachable() {
            serve(keyA);
            runner().run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);
                String token = signed(keyA);
                decoder.decode(token);

                keycloak.shutdown();
                Thread.sleep(20);

                assertThat(decoder.decode(token).getSubject()).isEqualTo("member-sub");
            });
        }

        @Test
        @DisplayName("picks up a rotated key without waiting for the refresh")
        void rotation() {
            serve(keyA);
            runner().withPropertyValues("ecclesiaflow.rest.jwt.jwks.refresh-interval=1h").run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);
                decoder.decode(signed(keyA));

                serve(keyA, keyB);
                Thread.sleep(20);

                assertThat(decoder.decode(signed(keyB)).getSubject()).isEqualTo("member-sub");
            });
        }

        @Test
        @DisplayName("refuses a token whose key the realm does not publish as invalid, which is a 401")
        void unknownKey() {
            serve(keyA);
            runner().run(context -> assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(signed(keyB)))
                    .isInstanceOf(BadJwtException.class));
        }

        @Test
        @DisplayName("without any key set loaded, fails as an infrastructure error, never as an invalid token")
        void neverLoaded() {
            answer.set(new MockResponse().setResponseCode(503));
            runner().run(context -> assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(signed(keyA)))
                    .isInstanceOf(JwtException.class)
                    .isNotInstanceOf(BadJwtException.class));
        }

        @Test
        @DisplayName("announces what happens to the keys through its listener")
        void listener() {
            runner().run(context -> assertThat(context).hasSingleBean(JwksEventListener.class));
        }

        @Test
        @DisplayName("refuses to start on a timeout of zero, which HttpURLConnection reads as none")
        void zeroTimeout() {
            runner().withPropertyValues("ecclesiaflow.rest.jwt.jwks.read-timeout=0s")
                    .run(context -> assertThat(context).getFailure().rootCause()
                            .hasMessageContaining("ecclesiaflow.rest.jwt.jwks.read-timeout"));
            runner().withPropertyValues("ecclesiaflow.rest.jwt.jwks.connect-timeout=-1s")
                    .run(context -> assertThat(context).getFailure().rootCause()
                            .hasMessageContaining("ecclesiaflow.rest.jwt.jwks.connect-timeout"));
        }

        @Test
        @DisplayName("refuses a missing timeout, or one HttpURLConnection cannot hold")
        void unusableTimeout() {
            RestJwtProperties.Jwks missing = new RestJwtProperties.Jwks();
            missing.setConnectTimeout(null);
            RestJwtProperties.Jwks tooLong = new RestJwtProperties.Jwks();
            tooLong.setReadTimeout(Duration.ofDays(30));

            assertThatThrownBy(() -> PlatformRestJwtDecoderAutoConfiguration.jwkSource(
                    "https://kc.example/certs", missing, Clock.systemUTC(), event -> { }))
                    .hasMessageContaining("connect-timeout");
            assertThatThrownBy(() -> PlatformRestJwtDecoderAutoConfiguration.jwkSource(
                    "https://kc.example/certs", tooLong, Clock.systemUTC(), event -> { }))
                    .hasMessageContaining("read-timeout");
        }

        @Test
        @DisplayName("refuses to start on a key set address that is not a URL")
        void notAUrl() {
            runner().withPropertyValues("spring.security.oauth2.resourceserver.jwt.jwk-set-uri=certs")
                    .run(context -> assertThat(context).getFailure()
                            .hasStackTraceContaining("spring.security.oauth2.resourceserver.jwt.jwk-set-uri is not a URL"));
        }

        private static String signed(RSAKey key) throws JOSEException {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(ISSUER)
                    .audience(List.of("ecclesiaflow-internal"))
                    .subject("member-sub")
                    .issueTime(new Date())
                    .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                    claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        }
    }

    @Nested
    @DisplayName("each refusal, published with its reason through the real decoder")
    class RefusalReasons {

        private static RSAKey realmKey;
        private static RSAKey foreignKey;
        private static MockWebServer keycloak;

        @BeforeAll
        static void startKeycloak() throws JOSEException, IOException {
            realmKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            foreignKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
            String jwks = new JWKSet(realmKey.toPublicJWK()).toString();
            keycloak = new MockWebServer();
            keycloak.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    if ("/down".equals(request.getPath())) {
                        return new MockResponse().setResponseCode(503);
                    }
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody(jwks);
                }
            });
            keycloak.start();
        }

        @AfterAll
        static void stopKeycloak() throws IOException {
            keycloak.shutdown();
        }

        private WebApplicationContextRunner runner(String certsPath) {
            return new WebApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(
                            PlatformRestJwtDecoderAutoConfiguration.class, PlatformSecurityCountersAutoConfiguration.class))
                    .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                    .withBean(Rejections.class, Rejections::new)
                    .withPropertyValues(
                            "spring.security.oauth2.resourceserver.jwt.issuer-uri=" + ISSUER,
                            "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=" + keycloak.url(certsPath));
        }

        /** A valid token first, as live traffic precedes an attack: it loads the keys and publishes nothing. */
        private RestTokenRejection reasonFor(String token) {
            AtomicReference<RestTokenRejection> reason = new AtomicReference<>();
            runner("/certs").run(context -> {
                JwtDecoder decoder = context.getBean(JwtDecoder.class);
                assertThat(decoder.decode(signed(realmKey, claims())).getSubject()).isEqualTo("member-sub");

                assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);

                List<RestTokenRejection> published = context.getBean(Rejections.class).reasons;
                assertThat(published).hasSize(1);
                reason.set(published.get(0));
            });
            return reason.get();
        }

        @Test
        @DisplayName("expired")
        void expired() throws JOSEException {
            // Issued before it expired, as the realm issues them: Spring refuses the reverse before any validator.
            assertThat(reasonFor(signed(realmKey, claims().issueTime(ago(900)).expirationTime(ago(600)))))
                    .isEqualTo(RestTokenRejection.EXPIRED);
        }

        @Test
        @DisplayName("not yet valid")
        void notYetValid() throws JOSEException {
            assertThat(reasonFor(signed(realmKey, claims().notBeforeTime(Date.from(Instant.now().plusSeconds(600))))))
                    .isEqualTo(RestTokenRejection.NOT_YET_VALID);
        }

        @Test
        @DisplayName("a kid the realm does not publish")
        void unknownKey() throws JOSEException {
            assertThat(reasonFor(signed(foreignKey, "stranger", claims()))).isEqualTo(RestTokenRejection.UNKNOWN_KEY);
        }

        @Test
        @DisplayName("a foreign key carrying the realm's real kid is a forged signature")
        void forgedSignature() throws JOSEException {
            assertThat(reasonFor(signed(foreignKey, claims()))).isEqualTo(RestTokenRejection.SIGNATURE);
        }

        @Test
        @DisplayName("HS256 under the realm's kid")
        void hs256() throws JOSEException {
            byte[] secret = new byte[32];
            new SecureRandom().nextBytes(secret);
            SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("realm-key").build(),
                    claims().build());
            token.sign(new MACSigner(secret));

            assertThat(reasonFor(token.serialize())).isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("an unsigned token, alg none")
        void none() {
            assertThat(reasonFor(new PlainJWT(claims().build()).serialize())).isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("another issuer")
        void issuer() throws JOSEException {
            assertThat(reasonFor(signed(realmKey, claims().issuer(FORGED_ISSUER)))).isEqualTo(RestTokenRejection.ISSUER);
        }

        @Test
        @DisplayName("without the required audience")
        void audience() throws JOSEException {
            assertThat(reasonFor(signed(realmKey, claims().audience("account")))).isEqualTo(RestTokenRejection.AUDIENCE);
        }

        @Test
        @DisplayName("a string that is not a token")
        void malformed() {
            assertThat(reasonFor("not-a-token")).isEqualTo(RestTokenRejection.MALFORMED);
        }

        @Test
        @DisplayName("an unreachable key set, still an infrastructure failure and never an invalid token")
        void keysUnavailable() {
            runner("/down").run(context -> {
                assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(signed(realmKey, claims())))
                        .isInstanceOf(JwtException.class)
                        .isNotInstanceOf(BadJwtException.class);

                assertThat(context.getBean(Rejections.class).reasons).containsExactly(RestTokenRejection.KEYS_UNAVAILABLE);
            });
        }

        @Test
        @DisplayName("reaches ef_rest_token_rejected_total, every other reason staying at zero")
        void counted() {
            runner("/certs").run(context -> {
                assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(signed(foreignKey, claims())))
                        .isInstanceOf(BadJwtException.class);

                MeterRegistry meters = context.getBean(MeterRegistry.class);
                for (RestTokenRejection reason : RestTokenRejection.values()) {
                    assertThat(meters.get(RestTokenMetrics.REJECTED_METRIC).tag("reason", reason.label())
                            .counter().count()).as(reason.label())
                            .isEqualTo(reason == RestTokenRejection.SIGNATURE ? 1 : 0);
                }
            });
        }

        private static JWTClaimsSet.Builder claims() {
            return new JWTClaimsSet.Builder()
                    .issuer(ISSUER)
                    .audience(List.of("account", "ecclesiaflow-internal"))
                    .subject("member-sub")
                    .issueTime(new Date())
                    .expirationTime(Date.from(Instant.now().plusSeconds(300)));
        }

        private static Date ago(long seconds) {
            return Date.from(Instant.now().minusSeconds(seconds));
        }

        private static String signed(RSAKey key, JWTClaimsSet.Builder claims) throws JOSEException {
            return signed(key, "realm-key", claims);
        }

        private static String signed(RSAKey key, String kid, JWTClaimsSet.Builder claims) throws JOSEException {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims.build());
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        }
    }

    /** Every reason published in the context, in order. */
    static class Rejections {

        final List<RestTokenRejection> reasons = new CopyOnWriteArrayList<>();

        @EventListener
        public void onRejected(RestTokenEvents.Rejected event) {
            reasons.add(event.reason());
        }
    }
}
