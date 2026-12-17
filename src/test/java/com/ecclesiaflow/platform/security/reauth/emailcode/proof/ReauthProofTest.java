package com.ecclesiaflow.platform.security.reauth.emailcode.proof;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReauthProofTest {

    private static final UUID CHALLENGE = UUID.fromString("0f8d6a3e-5b1c-4d7e-9a2b-3c4d5e6f7a8b");

    @Test
    @DisplayName("a proof prints its challenge, never its code")
    void proof() {
        assertThat(new ReauthProof(CHALLENGE, "042137").toString()).contains(CHALLENGE.toString())
                .doesNotContain("042137");
        assertThatThrownBy(() -> new ReauthProof(CHALLENGE, null)).isInstanceOf(NullPointerException.class);
    }
}
