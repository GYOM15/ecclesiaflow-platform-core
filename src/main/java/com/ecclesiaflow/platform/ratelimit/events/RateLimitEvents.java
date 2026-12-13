package com.ecclesiaflow.platform.ratelimit.events;

public final class RateLimitEvents {

    private RateLimitEvents() {
    }

    /** {@code cause} is {@code null} when Redis answered without a count. */
    public record CounterUnavailable(String ruleName, boolean failOpen, Throwable cause) {
    }

    /** Only a counter that answered full: a refusal while Redis is down is {@link CounterUnavailable}, not abuse. */
    public record Refused(String ruleName) {
    }
}
