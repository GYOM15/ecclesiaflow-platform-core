package com.ecclesiaflow.platform.security.jwt.events;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;

/** DEBUG: a burst of forged tokens would flood the log too; ef_rest_token_rejected_total carries the signal. */
@Slf4j
public class RestTokenEventListener {

    @EventListener
    public void onRejected(RestTokenEvents.Rejected event) {
        log.debug("REST-JWT: ❌ Token refused ({})", event.reason().label());
    }
}
