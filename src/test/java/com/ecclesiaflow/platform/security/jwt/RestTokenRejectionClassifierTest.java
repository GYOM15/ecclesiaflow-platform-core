package com.ecclesiaflow.platform.security.jwt;

import com.ecclesiaflow.platform.security.RestJwtProperties;
import com.ecclesiaflow.platform.security.jwks.FaultTolerantJwkSource;
import com.nimbusds.jose.EncryptionMethod;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWEAlgorithm;
import com.nimbusds.jose.JWEHeader;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.RemoteKeySourceException;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSAEncrypter;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.BadJWSException;
import com.nimbusds.jose.util.Resource;
import com.nimbusds.jwt.EncryptedJWT;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Real signed tokens, and the exceptions Spring's decoder actually wraps around Nimbus's refusals. */
class RestTokenRejectionClassifierTest {

    private static final String ISSUER = "https://kc.example/realms/ecclesiaflow";
    private static final String AUDIENCE = "ecclesiaflow-internal";
    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static final JwtException INVALID_SIGNATURE =
            new BadJwtException("decode failed", new BadJWSException("Signed JWT rejected: Invalid signature"));
    private static final JwtException NO_MATCHING_KEY = new BadJwtException("decode failed",
            new BadJOSEException("Signed JWT rejected: Another algorithm expected, or no matching key(s) found"));
    private static final JwtException KEYS_DOWN = new JwtException("decode failed",
            new RemoteKeySourceException("The JWK set could not be loaded", new IOException("refused")));

    private static RSAKey realmKey;
    private static RSAKey foreignKey;

    private final FaultTolerantJwkSource keys = new FaultTolerantJwkSource(certsUrl(),
            url -> new Resource(new JWKSet(realmKey.toPublicJWK()).toString(), "application/json"),
            new RestJwtProperties.Jwks(), CLOCK, event -> { });
    private final RestTokenRejectionClassifier classifier =
            new RestTokenRejectionClassifier(JWSAlgorithm.RS256, keys, ISSUER, AUDIENCE, CLOCK);

    @BeforeAll
    static void generateKeys() throws JOSEException {
        realmKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
        foreignKey = new RSAKeyGenerator(2048).keyID("realm-key").generate();
    }

    @BeforeEach
    void loadTheRealmKeys() throws KeySourceException {
        keys.get(new JWKSelector(new JWKMatcher.Builder().keyID("realm-key").build()), null);
    }

    @Nested
    @DisplayName("the header, read first")
    class Header {

        @Test
        @DisplayName("a string that is not a token, or no string at all, is malformed")
        void unreadable() {
            assertThat(classifier.classify("not-a-token", NO_MATCHING_KEY)).isEqualTo(RestTokenRejection.MALFORMED);
            assertThat(classifier.classify("e30.e30.e30", NO_MATCHING_KEY)).isEqualTo(RestTokenRejection.MALFORMED);
            assertThat(classifier.classify(null, NO_MATCHING_KEY)).isEqualTo(RestTokenRejection.MALFORMED);
        }

        @Test
        @DisplayName("HS256 under the realm's own kid is the algorithm, not the key nor the signature")
        void hs256() throws JOSEException {
            byte[] secret = new byte[32];
            new SecureRandom().nextBytes(secret);
            SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("realm-key").build(),
                    validClaims().build());
            token.sign(new MACSigner(secret));

            assertThat(classifier.classify(token.serialize(), NO_MATCHING_KEY))
                    .isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("an unsigned token (alg none) is the algorithm")
        void none() {
            String token = new PlainJWT(validClaims().build()).serialize();

            assertThat(classifier.classify(token, new BadJwtException("Unsupported algorithm of none")))
                    .isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("RS512 signed with the realm's key is the algorithm: only RS256 is accepted")
        void anotherRsaAlgorithm() throws JOSEException {
            SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS512).keyID("realm-key").build(),
                    validClaims().build());
            token.sign(new RSASSASigner(realmKey));

            assertThat(classifier.classify(token.serialize(), NO_MATCHING_KEY))
                    .isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("an encrypted token is the algorithm")
        void encrypted() throws JOSEException {
            EncryptedJWT token = new EncryptedJWT(
                    new JWEHeader.Builder(JWEAlgorithm.RSA_OAEP_256, EncryptionMethod.A128GCM).keyID("realm-key")
                            .build(),
                    validClaims().build());
            token.encrypt(new RSAEncrypter(realmKey.toRSAPublicKey()));

            assertThat(classifier.classify(token.serialize(), NO_MATCHING_KEY))
                    .isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("a wrong algorithm wins over an unreachable key set")
        void algorithmBeforeKeys() {
            String token = new PlainJWT(validClaims().build()).serialize();

            assertThat(classifier.classify(token, KEYS_DOWN)).isEqualTo(RestTokenRejection.ALGORITHM);
        }

        @Test
        @DisplayName("an RS256 token whose payload is not a claim set is malformed")
        void unreadablePayload() throws JOSEException {
            JWSObject token = new JWSObject(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("realm-key").build(),
                    new Payload("not a claim set"));
            token.sign(new RSASSASigner(realmKey));

            assertThat(classifier.classify(token.serialize(), new BadJwtException("Malformed payload")))
                    .isEqualTo(RestTokenRejection.MALFORMED);
        }
    }

    @Nested
    @DisplayName("an RS256 token refused before its claims were checked")
    class BeforeTheClaims {

        @Test
        @DisplayName("an unreachable key set is keys_unavailable, whatever the kid")
        void keysUnavailable() throws JOSEException {
            assertThat(classifier.classify(rs256(realmKey, "realm-key", validClaims()), KEYS_DOWN))
                    .isEqualTo(RestTokenRejection.KEYS_UNAVAILABLE);
            assertThat(classifier.classify(rs256(foreignKey, "stranger", validClaims()), KEYS_DOWN))
                    .isEqualTo(RestTokenRejection.KEYS_UNAVAILABLE);
        }

        @Test
        @DisplayName("a kid the realm does not publish is unknown_key")
        void unknownKey() throws JOSEException {
            assertThat(classifier.classify(rs256(foreignKey, "stranger", validClaims()), NO_MATCHING_KEY))
                    .isEqualTo(RestTokenRejection.UNKNOWN_KEY);
        }

        @Test
        @DisplayName("a foreign key carrying the realm's real kid is signature: a forgery")
        void forgedSignature() throws JOSEException {
            assertThat(classifier.classify(rs256(foreignKey, "realm-key", validClaims()), INVALID_SIGNATURE))
                    .isEqualTo(RestTokenRejection.SIGNATURE);
        }

        @Test
        @DisplayName("a forged signature without any kid is signature too")
        void forgedSignatureWithoutKid() throws JOSEException {
            assertThat(classifier.classify(rs256(foreignKey, null, validClaims()), INVALID_SIGNATURE))
                    .isEqualTo(RestTokenRejection.SIGNATURE);
        }

        @Test
        @DisplayName("any other failure on a known kid is other")
        void other() throws JOSEException {
            String token = rs256(realmKey, "realm-key", validClaims());

            assertThat(classifier.classify(token, NO_MATCHING_KEY)).isEqualTo(RestTokenRejection.OTHER);
            assertThat(classifier.classify(token, new IllegalStateException("unexpected")))
                    .isEqualTo(RestTokenRejection.OTHER);
        }

        @Test
        @DisplayName("a cause chain that loops back on itself ends as other, without holding the thread")
        void cyclicCauses() throws JOSEException {
            RuntimeException first = new RuntimeException("first");
            RuntimeException second = new RuntimeException("second", first);
            first.initCause(second);

            assertThat(classifier.classify(rs256(realmKey, "realm-key", validClaims()), first))
                    .isEqualTo(RestTokenRejection.OTHER);
        }
    }

    @Nested
    @DisplayName("an RS256 token refused by the validators, named by its verified claims")
    class ByTheClaims {

        @Test
        @DisplayName("past its expiry and the minute of skew is expired")
        void expired() throws JOSEException {
            JWTClaimsSet.Builder claims = validClaims()
                    .issueTime(Date.from(NOW.minusSeconds(900)))
                    .expirationTime(Date.from(NOW.minusSeconds(600)));

            assertThat(classify(claims)).isEqualTo(RestTokenRejection.EXPIRED);
        }

        @Test
        @DisplayName("expired within the minute of skew the validator grants is not expired")
        void withinTheSkew() throws JOSEException {
            JWTClaimsSet.Builder claims = validClaims().expirationTime(Date.from(NOW.minusSeconds(30)));

            assertThat(classify(claims)).isEqualTo(RestTokenRejection.OTHER);
        }

        @Test
        @DisplayName("not valid before a time past the minute of skew is not_yet_valid")
        void notYetValid() throws JOSEException {
            JWTClaimsSet.Builder claims = validClaims().notBeforeTime(Date.from(NOW.plusSeconds(600)));

            assertThat(classify(claims)).isEqualTo(RestTokenRejection.NOT_YET_VALID);
        }

        @Test
        @DisplayName("another issuer is issuer")
        void issuer() throws JOSEException {
            assertThat(classify(validClaims().issuer("https://evil.example/realms/forged")))
                    .isEqualTo(RestTokenRejection.ISSUER);
        }

        @Test
        @DisplayName("without the required audience is audience")
        void audience() throws JOSEException {
            assertThat(classify(validClaims().audience("account"))).isEqualTo(RestTokenRejection.AUDIENCE);
            assertThat(classify(validClaims().audience((String) null))).isEqualTo(RestTokenRejection.AUDIENCE);
        }

        @Test
        @DisplayName("expired and from another issuer is expired: the timestamps are checked first")
        void firstFaultWins() throws JOSEException {
            JWTClaimsSet.Builder claims = validClaims()
                    .issueTime(Date.from(NOW.minusSeconds(900)))
                    .expirationTime(Date.from(NOW.minusSeconds(600)))
                    .issuer("https://evil.example/realms/forged");

            assertThat(classify(claims)).isEqualTo(RestTokenRejection.EXPIRED);
        }

        @Test
        @DisplayName("claims the classifier finds sound leave the refusal as other")
        void soundClaims() throws JOSEException {
            assertThat(classify(validClaims().notBeforeTime(Date.from(NOW.minusSeconds(60)))))
                    .isEqualTo(RestTokenRejection.OTHER);
        }

        @Test
        @DisplayName("with no audience to require, no time claim and the right issuer, it is other")
        void nothingToBlame() throws JOSEException {
            RestTokenRejectionClassifier noAudience =
                    new RestTokenRejectionClassifier(JWSAlgorithm.RS256, keys, ISSUER, "", CLOCK);
            JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject("member-sub");

            assertThat(noAudience.classify(rs256(realmKey, "realm-key", claims), validationFailure()))
                    .isEqualTo(RestTokenRejection.OTHER);
        }

        private RestTokenRejection classify(JWTClaimsSet.Builder claims) throws JOSEException {
            return classifier.classify(rs256(realmKey, "realm-key", claims), validationFailure());
        }
    }

    private static JwtValidationException validationFailure() {
        return new JwtValidationException("Unable to validate Jwt", List.of(new OAuth2Error("invalid_token")));
    }

    private static JWTClaimsSet.Builder validClaims() {
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject("member-sub")
                .issueTime(Date.from(NOW.minusSeconds(60)))
                .expirationTime(Date.from(NOW.plusSeconds(300)));
    }

    private static String rs256(RSAKey signer, String kid, JWTClaimsSet.Builder claims) throws JOSEException {
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims.build());
        token.sign(new RSASSASigner(signer));
        return token.serialize();
    }

    private static URL certsUrl() {
        try {
            return URI.create("http://keycloak:8080/realms/ecclesiaflow/protocol/openid-connect/certs").toURL();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
