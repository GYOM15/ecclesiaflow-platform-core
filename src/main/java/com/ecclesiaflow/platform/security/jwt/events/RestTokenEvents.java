package com.ecclesiaflow.platform.security.jwt.events;

import com.ecclesiaflow.platform.security.jwt.RestTokenRejection;

/** Refused REST tokens, published by the decoder, which never logs: listeners turn them into logs and counts. */
public final class RestTokenEvents {

    private RestTokenEvents() {
    }

    /** Carries the reason only: never the token, its subject or the caller's address. */
    public record Rejected(RestTokenRejection reason) {
    }
}
