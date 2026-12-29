package com.ecclesiaflow.platform.messaging.retry.inplace;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.target.SingletonTargetSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InPlaceRetryTest {

    /** The shape the listener container invokes: the channel, then the message. */
    interface Delivery {
        void deliver(Object channel, Object message);
    }

    private static final Message MESSAGE = new Message("fact".getBytes(), new MessageProperties());

    private final AtomicInteger tries = new AtomicInteger();

    private Delivery listener(int attempts, int failures, RuntimeException failure) {
        Delivery listener = (channel, message) -> {
            if (tries.incrementAndGet() <= failures) {
                throw failure;
            }
        };
        ProxyFactory proxy = new ProxyFactory(Delivery.class, new SingletonTargetSource(listener));
        proxy.addAdvice(InPlaceRetry.of(attempts, Duration.ofMillis(1), 2.0, Duration.ofMillis(5)));
        return (Delivery) proxy.getProxy();
    }

    @Test
    @DisplayName("a passing failure loses nothing: the delivery goes through on its last try")
    void passesOnTheLastTry() {
        assertThatCode(() -> listener(4, 3, new IllegalStateException("database away")).deliver("channel", MESSAGE))
                .doesNotThrowAnyException();
        assertThat(tries).hasValue(4);
    }

    @Test
    @DisplayName("past its tries, all counted, the delivery is rejected to the dead letters, never requeued")
    void rejectsPastItsTries() {
        assertThatThrownBy(() -> listener(4, 99, new IllegalStateException("database away")).deliver("channel", MESSAGE))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .satisfies(refused -> assertThat(causes(refused)).contains(AmqpRejectAndDontRequeueException.class));
        assertThat(tries).hasValue(4);
    }

    @Test
    @DisplayName("one try means no retry at all")
    void oneTry() {
        assertThatThrownBy(() -> listener(1, 99, new IllegalStateException("x")).deliver("channel", MESSAGE));
        assertThat(tries).hasValue(1);
    }

    @Test
    @DisplayName("an unreadable message, or one refused outright, is tried once, wrapped by the container or not")
    void neverRetriesWhatCannotChange() {
        for (RuntimeException failure : new RuntimeException[]{
                new MessageConversionException("not a protobuf"),
                new AmqpRejectAndDontRequeueException("forged"),
                new ListenerExecutionFailedException("listener failed", new MessageConversionException("not a protobuf"), MESSAGE)}) {
            tries.set(0);
            assertThatThrownBy(() -> listener(4, 99, failure).deliver("channel", MESSAGE));
            assertThat(tries).as(failure.toString()).hasValue(1);
        }
    }

    @Test
    @DisplayName("a count without a first try is refused where it is written")
    void refusesNoTry() {
        assertThatIllegalArgumentException().isThrownBy(() -> InPlaceRetry.of(0, Duration.ofSeconds(1), 2.0, Duration.ofSeconds(1)));
    }

    private static List<Class<?>> causes(Throwable failure) {
        List<Class<?>> all = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            all.add(cause.getClass());
        }
        return all;
    }
}
