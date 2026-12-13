package com.ecclesiaflow.platform.security.jwt;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class RestTokenRejectionTest {

    @Test
    @DisplayName("the labels are the closed list the alerts and the back-office read, in lower snake case")
    void labels() {
        assertThat(Arrays.stream(RestTokenRejection.values()).map(RestTokenRejection::label))
                .containsExactly("expired", "not_yet_valid", "signature", "algorithm", "unknown_key", "issuer",
                        "audience", "malformed", "keys_unavailable", "other");
    }
}
