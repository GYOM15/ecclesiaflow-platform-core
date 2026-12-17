package com.ecclesiaflow.platform.security.reauth.emailcode.challenge;

import com.ecclesiaflow.platform.security.reauth.emailcode.delivery.EmailCodeIssue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailCodeChallengeTest {

    private static final UUID CHALLENGE = UUID.fromString("0f8d6a3e-5b1c-4d7e-9a2b-3c4d5e6f7a8b");

    @Test
    @DisplayName("an issue prints neither its subject, its address nor its binding")
    void issue() {
        EmailCodeIssue issue = new EmailCodeIssue("3f2c1d4e-sub", "Subscription.Cancel", "billing.cancel",
                "ab".repeat(32), true, "caleb@gmail.com", "fr");

        assertThat(issue.toString()).contains("Subscription.Cancel").doesNotContain("3f2c1d4e", "caleb", "abab");
        assertThatThrownBy(() -> new EmailCodeIssue("s", "a", null, "d", false, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a challenge needs its id, subject, binding, status and lifetimes")
    void challengeRequires() {
        Instant now = Instant.parse("2026-11-14T10:00:00Z");

        assertThatThrownBy(() -> new EmailCodeChallenge(CHALLENGE, "s", "a", "g", null, false, null, 0, now, now,
                now, EmailCodeStatus.PENDING, now, now, null)).isInstanceOf(NullPointerException.class);
        EmailCodeChallenge open = EmailCodeChallenge.open(CHALLENGE, new EmailCodeIssue("s", "a", "g", "d", false,
                "x@y.z", null), "c", now);
        assertThat(open.codeUsableAt(now)).isTrue();
        assertThat(open.voided(now).codeLiveAt(now)).isFalse();
        assertThat(open.consumed(now).openAt(now)).isFalse();
        assertThat(open.codeUsableAt(now.plus(Duration.ofMinutes(10)))).isFalse();
    }
}
