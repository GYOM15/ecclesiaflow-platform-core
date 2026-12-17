package com.ecclesiaflow.platform.security.jwt.events;

import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestTokenEventListenerTest {

    private final RestTokenEventListener listener = new RestTokenEventListener();
    private final LogCaptor logs = LogCaptor.forClass(RestTokenEventListener.class);

    @AfterEach
    void tearDown() {
        logs.close();
    }

    @Test
    @DisplayName("a refusal is a DEBUG line naming its reason, and nothing else")
    void debugLine() {
        logs.setLogLevelToDebug();

        listener.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.UNKNOWN_KEY));

        assertThat(logs.getDebugLogs()).singleElement().asString()
                .isEqualTo("REST-JWT: ❌ Token refused (unknown_key)");
    }

    @Test
    @DisplayName("writes nothing above DEBUG")
    void quietAboveDebug() {
        logs.setLogLevelToInfo();

        listener.onRejected(new RestTokenEvents.Rejected(RestTokenRejection.SIGNATURE));

        assertThat(logs.getLogs()).isEmpty();
    }
}
