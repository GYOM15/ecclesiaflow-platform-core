package com.ecclesiaflow.platform.web.observation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RequestClientsTest {

    static Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("t").header("alg", "none")
                .subject("3f2c1d4e-1111-4222-8333-944455556666")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                .claims(all -> all.putAll(claims))
                .build();
    }

    static JwtAuthenticationToken token(String azp) {
        return new JwtAuthenticationToken(jwt(azp == null ? Map.of("scope", "openid") : Map.of("azp", azp)), List.of());
    }

    @Nested
    @DisplayName("of an authenticated access token")
    class OfToken {

        @ParameterizedTest(name = "{0} reads {1}")
        @CsvSource({
                "ecclesiaflow-frontend, web",
                "ecclesiaflow-mobile-ios, ios",
                "ecclesiaflow-mobile-android, android",
                "ecclesiaflow-backoffice, backoffice",
                "ecclesiaflow-moderation-cli, moderation-cli",
                "ecclesiaflow-billing-cli, billing-cli",
                "ecclesiaflow-auth-backend, auth",
                "ecclesiaflow-members-backend, members",
                "ecclesiaflow-church-backend, church",
                "ecclesiaflow-communication-backend, communication",
                "ecclesiaflow-chat-backend, chat",
                "ecclesiaflow-billing-backend, billing"})
        @DisplayName("names each client of the realm")
        void namesEachKnownClient(String azp, String name) {
            assertThat(RequestClients.of(token(azp))).isEqualTo(name);
        }

        @Test
        @DisplayName("reads other for a client the list does not name, never the client id itself")
        void unknownClient() {
            assertThat(RequestClients.of(token("church-42-admin@example.org"))).isEqualTo(RequestClients.OTHER);
            assertThat(RequestClients.of(token("ECCLESIAFLOW-FRONTEND"))).isEqualTo(RequestClients.OTHER);
            assertThat(RequestClients.of(token(""))).isEqualTo(RequestClients.OTHER);
        }

        @Test
        @DisplayName("reads other for a token without azp")
        void noAzp() {
            assertThat(RequestClients.of(token(null))).isEqualTo(RequestClients.OTHER);
        }

        @Test
        @DisplayName("reads other for an azp that is not a string")
        void azpNotAString() {
            JwtAuthenticationToken token = new JwtAuthenticationToken(
                    jwt(Map.of("azp", List.of("ecclesiaflow-frontend", "ecclesiaflow-backoffice"))), List.of());

            assertThat(RequestClients.of(token)).isEqualTo(RequestClients.OTHER);
        }
    }

    @Nested
    @DisplayName("without an authenticated access token")
    class WithoutToken {

        @Test
        @DisplayName("reads none without an authentication")
        void noAuthentication() {
            assertThat(RequestClients.of(null)).isEqualTo(RequestClients.NONE);
        }

        @Test
        @DisplayName("reads none for an access token not authenticated")
        void unauthenticatedToken() {
            JwtAuthenticationToken token = token("ecclesiaflow-frontend");
            token.setAuthenticated(false);

            assertThat(RequestClients.of(token)).isEqualTo(RequestClients.NONE);
        }

        @Test
        @DisplayName("reads none for an authentication that is not an access token")
        void notAnAccessToken() {
            assertThat(RequestClients.of(new TestingAuthenticationToken("ecclesiaflow-frontend", "x", "ROLE_A")))
                    .isEqualTo(RequestClients.NONE);
            assertThat(RequestClients.of(UsernamePasswordAuthenticationToken.authenticated("u", "p", List.of())))
                    .isEqualTo(RequestClients.NONE);
        }
    }

    @Test
    @DisplayName("ofAzp maps a client id, other for null or unknown")
    void ofAzp() {
        assertThat(RequestClients.ofAzp("ecclesiaflow-mobile-ios")).isEqualTo("ios");
        assertThat(RequestClients.ofAzp(null)).isEqualTo(RequestClients.OTHER);
        assertThat(RequestClients.ofAzp("ecclesiaflow-appointments-backend")).isEqualTo(RequestClients.OTHER);
    }

    @Test
    @DisplayName("the tag takes fourteen short, stable values and nothing else")
    void closedSet() {
        assertThat(RequestClients.names()).containsExactlyInAnyOrder(
                "web", "ios", "android", "backoffice", "moderation-cli", "billing-cli",
                "auth", "members", "church", "communication", "chat", "billing", "none", "other");
        assertThat(RequestClients.names()).allMatch(name -> name.matches("[a-z][a-z-]{1,15}"));
    }
}
