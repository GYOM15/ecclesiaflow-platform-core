package com.ecclesiaflow.platform.messaging.retry.inplace;

import org.aopalliance.aop.Advice;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.core.retry.RetryPolicy;

import java.time.Duration;

/**
 * Tries a delivery again where it stands, so a passing failure loses no event, then rejects it to the queue's dead
 * letters. A message that cannot be read, or one a listener refused outright, goes there at once: another try cannot
 * change the answer.
 */
public final class InPlaceRetry {

    private InPlaceRetry() {
    }

    /** @param attempts every try counted, the first included, where Spring counts the retries alone */
    public static Advice of(int attempts, Duration firstDelay, double multiplier, Duration maxDelay) {
        if (attempts < 1) {
            throw new IllegalArgumentException("A delivery is tried at least once");
        }
        return RetryInterceptorBuilder.stateless()
                .retryPolicy(RetryPolicy.builder()
                        .maxRetries(attempts - 1L)
                        .delay(firstDelay)
                        .multiplier(multiplier)
                        .maxDelay(maxDelay)
                        .predicate(InPlaceRetry::mayPass)
                        .build())
                .recoverer(new RejectAndDontRequeueRecoverer())
                .build();
    }

    // The container wraps what a listener throws: the reason sits in the causes.
    private static boolean mayPass(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof MessageConversionException || cause instanceof AmqpRejectAndDontRequeueException) {
                return false;
            }
        }
        return true;
    }
}
