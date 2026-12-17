package com.ecclesiaflow.platform.messaging.outbox.relay;

import com.ecclesiaflow.platform.messaging.outbox.OutboxMessage;

/** {@code attempts} counts the failed broker attempts made before this claim. */
public record ClaimedOutboxMessage(long id, int attempts, OutboxMessage message) {
}
