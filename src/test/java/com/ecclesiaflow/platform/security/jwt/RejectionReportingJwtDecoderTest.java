package com.ecclesiaflow.platform.security.jwt;

import com.ecclesiaflow.platform.security.jwt.events.RestTokenEvents;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RejectionReportingJwtDecoderTest {

    private final JwtDecoder inner = mock(JwtDecoder.class);
    private final RestTokenRejectionClassifier classifier = mock(RestTokenRejectionClassifier.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final RejectionReportingJwtDecoder decoder = new RejectionReportingJwtDecoder(inner, classifier, events);

    @Test
    @DisplayName("an accepted token comes back as the decoder built it, and nothing is published")
    void accepted() {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "RS256").subject("member-sub")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build();
        when(inner.decode("token")).thenReturn(jwt);

        assertThat(decoder.decode("token")).isSameAs(jwt);
        verifyNoInteractions(classifier, events);
    }

    @Test
    @DisplayName("a refused token rethrows the decoder's own exception, once its reason is published")
    void refused() {
        BadJwtException refusal = new BadJwtException("Invalid signature");
        when(inner.decode("forged")).thenThrow(refusal);
        when(classifier.classify("forged", refusal)).thenReturn(RestTokenRejection.SIGNATURE);

        assertThat(catchThrowable(() -> decoder.decode("forged"))).isSameAs(refusal);
        verify(events).publishEvent(new RestTokenEvents.Rejected(RestTokenRejection.SIGNATURE));
    }

    @Test
    @DisplayName("an infrastructure failure keeps its type, so it is never turned into a 401")
    void infrastructureFailure() {
        JwtException outage = new JwtException("The JWK set could not be loaded");
        when(inner.decode("token")).thenThrow(outage);
        when(classifier.classify("token", outage)).thenReturn(RestTokenRejection.KEYS_UNAVAILABLE);

        assertThat(catchThrowable(() -> decoder.decode("token"))).isSameAs(outage).isNotInstanceOf(BadJwtException.class);
        verify(events).publishEvent(new RestTokenEvents.Rejected(RestTokenRejection.KEYS_UNAVAILABLE));
    }

    @Test
    @DisplayName("a classifier that fails on what the caller sent still lets the decoder's refusal through")
    void classifierFails() {
        BadJwtException refusal = new BadJwtException("Malformed token");
        when(inner.decode("garbage")).thenThrow(refusal);
        when(classifier.classify("garbage", refusal)).thenThrow(new IllegalArgumentException("unparseable"));

        assertThat(catchThrowable(() -> decoder.decode("garbage"))).isSameAs(refusal);
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("a listener that fails still lets the decoder's refusal through")
    void listenerFails() {
        BadJwtException refusal = new BadJwtException("Jwt expired");
        when(inner.decode("stale")).thenThrow(refusal);
        when(classifier.classify("stale", refusal)).thenReturn(RestTokenRejection.EXPIRED);
        doThrow(new IllegalStateException("listener down")).when(events).publishEvent(any(Object.class));

        assertThat(catchThrowable(() -> decoder.decode("stale"))).isSameAs(refusal);
    }
}
