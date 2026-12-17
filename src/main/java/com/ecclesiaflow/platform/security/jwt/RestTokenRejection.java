package com.ecclesiaflow.platform.security.jwt;

import java.util.Locale;

/**
 * Why the REST plane refused a bearer token. A closed list: each value is a label of
 * {@code ef_rest_token_rejected_total}, so a new one is added, never renamed.
 */
public enum RestTokenRejection {
    EXPIRED,
    NOT_YET_VALID,
    /** A key the realm publishes, a signature it did not make: a forgery, not a stale token. */
    SIGNATURE,
    ALGORITHM,
    UNKNOWN_KEY,
    ISSUER,
    AUDIENCE,
    MALFORMED,
    /** The key set could not be read: an outage, not the caller's fault. */
    KEYS_UNAVAILABLE,
    OTHER;

    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }
}
