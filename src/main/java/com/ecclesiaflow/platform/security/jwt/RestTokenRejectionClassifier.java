package com.ecclesiaflow.platform.security.jwt;

import com.ecclesiaflow.platform.security.jwks.FaultTolerantJwkSource;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.proc.BadJWSException;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.util.StringUtils;

import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.Optional;

/**
 * Names why the decoder refused a token by reading the token itself: Nimbus throws the same exception for an
 * algorithm it refuses and for a key it does not hold. The header comes first, so a token signed with HS256 or
 * {@code none} is {@code algorithm} whatever else is wrong with it. Called after a refusal only, so an accepted
 * token is parsed once, and after the key source's own reload, so an unknown {@code kid} is unknown for good.
 */
public class RestTokenRejectionClassifier {

    // Spring's JwtTimestampValidator default, the one JwtValidators.createDefaultWithIssuer gives the decoder.
    static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

    // Exceptions never chain this deep; the bound keeps a cyclic chain from holding a request thread.
    private static final int MAX_CAUSE_DEPTH = 16;

    private final JWSAlgorithm algorithm;
    private final FaultTolerantJwkSource keys;
    private final String issuer;
    private final String audience;
    private final Clock clock;

    /**
     * @param algorithm the only one the decoder's key selector accepts
     * @param audience  blank when the decoder checks none, as {@code ecclesiaflow.rest.jwt.audience} allows
     */
    public RestTokenRejectionClassifier(JWSAlgorithm algorithm, FaultTolerantJwkSource keys, String issuer,
                                        String audience, Clock clock) {
        this.algorithm = Objects.requireNonNull(algorithm, "algorithm");
        this.keys = Objects.requireNonNull(keys, "keys");
        this.issuer = Objects.requireNonNull(issuer, "issuer");
        this.audience = audience;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public RestTokenRejection classify(String token, Exception failure) {
        Optional<JWT> parsed = parse(token);
        if (parsed.isEmpty()) {
            return RestTokenRejection.MALFORMED;
        }
        if (!(parsed.get() instanceof SignedJWT signed) || !algorithm.equals(signed.getHeader().getAlgorithm())) {
            return RestTokenRejection.ALGORITHM;
        }
        Optional<JWTClaimsSet> claims = claims(signed);
        if (claims.isEmpty()) {
            return RestTokenRejection.MALFORMED;
        }
        if (causedBy(failure, KeySourceException.class)) {
            return RestTokenRejection.KEYS_UNAVAILABLE;
        }
        // The validators only run on a verified signature, so these claims are the realm's own.
        if (failure instanceof JwtValidationException) {
            return byClaims(claims.get());
        }
        String kid = signed.getHeader().getKeyID();
        if (kid != null && !keys.holds(kid)) {
            return RestTokenRejection.UNKNOWN_KEY;
        }
        if (causedBy(failure, BadJWSException.class)) {
            return RestTokenRejection.SIGNATURE;
        }
        return RestTokenRejection.OTHER;
    }

    // In the order the decoder's validators run, so a token wrong twice always gets the same name.
    private RestTokenRejection byClaims(JWTClaimsSet claims) {
        Instant now = clock.instant();
        Date expiresAt = claims.getExpirationTime();
        if (expiresAt != null && now.minus(CLOCK_SKEW).isAfter(expiresAt.toInstant())) {
            return RestTokenRejection.EXPIRED;
        }
        Date notBefore = claims.getNotBeforeTime();
        if (notBefore != null && now.plus(CLOCK_SKEW).isBefore(notBefore.toInstant())) {
            return RestTokenRejection.NOT_YET_VALID;
        }
        if (!issuer.equals(claims.getIssuer())) {
            return RestTokenRejection.ISSUER;
        }
        if (StringUtils.hasText(audience) && !claims.getAudience().contains(audience)) {
            return RestTokenRejection.AUDIENCE;
        }
        return RestTokenRejection.OTHER;
    }

    // Whatever the caller sent: a token Nimbus cannot even split is malformed, never a failure of the count.
    private static Optional<JWT> parse(String token) {
        try {
            return Optional.of(JWTParser.parse(token));
        } catch (ParseException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static Optional<JWTClaimsSet> claims(SignedJWT token) {
        try {
            return Optional.of(token.getJWTClaimsSet());
        } catch (ParseException unreadable) {
            return Optional.empty();
        }
    }

    private static boolean causedBy(Throwable failure, Class<? extends Throwable> type) {
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (type.isInstance(cause)) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
