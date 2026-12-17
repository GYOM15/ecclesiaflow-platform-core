package com.ecclesiaflow.platform.security.jwt;

import com.ecclesiaflow.platform.security.jwt.events.RestTokenEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * Publishes why a token was refused, then rethrows the decoder's own exception: what is accepted, what is refused
 * and the status it gets stay the decoder's alone.
 */
@RequiredArgsConstructor
public class RejectionReportingJwtDecoder implements JwtDecoder {

    private final JwtDecoder decoder;
    private final RestTokenRejectionClassifier classifier;
    private final ApplicationEventPublisher events;

    @Override
    public Jwt decode(String token) throws JwtException {
        try {
            return decoder.decode(token);
        } catch (RuntimeException refusal) {
            report(token, refusal);
            throw refusal;
        }
    }

    private void report(String token, RuntimeException refusal) {
        try {
            events.publishEvent(new RestTokenEvents.Rejected(classifier.classify(token, refusal)));
        } catch (RuntimeException countFailure) {
            // The classifier parses what the caller sent: a 401 must not turn into a 500 because counting failed.
        }
    }
}
