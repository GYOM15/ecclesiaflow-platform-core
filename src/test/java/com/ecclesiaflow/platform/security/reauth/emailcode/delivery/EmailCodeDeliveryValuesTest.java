package com.ecclesiaflow.platform.security.reauth.emailcode.delivery;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailCodeDeliveryValuesTest {

    @Test
    @DisplayName("a delivery prints neither its code nor its address")
    void delivery() {
        EmailCodeDelivery delivery = new EmailCodeDelivery("caleb@gmail.com", "042137", "billing.cancel",
                Duration.ofMinutes(10), "fr");

        assertThat(delivery.toString()).contains("billing.cancel").doesNotContain("042137", "caleb");
        assertThatThrownBy(() -> new EmailCodeDelivery(null, "042137", "g", Duration.ZERO, null))
                .isInstanceOf(NullPointerException.class);
    }
}
