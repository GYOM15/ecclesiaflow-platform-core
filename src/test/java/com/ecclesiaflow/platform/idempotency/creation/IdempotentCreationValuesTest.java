package com.ecclesiaflow.platform.idempotency.creation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What the creator returns, and what the module's table hands back. */
class IdempotentCreationValuesTest {

    @Test
    @DisplayName("a record names its row and its fingerprint, an outcome its resource")
    void requiredParts() {
        assertThatThrownBy(() -> new IdempotentRecord<>("row", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new IdempotentRecord<>(null, "f")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> CreationOutcome.created(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("an outcome tells a creation from a replay")
    void outcome() {
        assertThat(CreationOutcome.created("row").replayed()).isFalse();
        assertThat(CreationOutcome.replay("row").replayed()).isTrue();
        assertThat(CreationOutcome.replay("row").resource()).isEqualTo("row");
    }
}
