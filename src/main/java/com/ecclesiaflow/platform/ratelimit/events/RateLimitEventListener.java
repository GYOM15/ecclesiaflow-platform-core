package com.ecclesiaflow.platform.ratelimit.events;

import com.ecclesiaflow.platform.logging.SecurityMaskingUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;

/** A blind counter is a WARN either way: a limiter that silently stops counting looks exactly like one that works. */
@Slf4j
public class RateLimitEventListener {

    @EventListener
    public void onCounterUnavailable(RateLimitEvents.CounterUnavailable event) {
        String cause = event.cause() == null
                ? "Redis returned no count"
                : event.cause().getClass().getSimpleName() + ": " + SecurityMaskingUtils.rootMessage(event.cause());
        if (event.failOpen()) {
            log.warn("RATE-LIMIT: ⚠ Rule '{}' not enforced — the counter could not be read ({})",
                    event.ruleName(), cause);
        } else {
            log.warn("RATE-LIMIT: ❌ Rule '{}' refusing — the counter could not be read ({})",
                    event.ruleName(), cause);
        }
    }

    // DEBUG: a flood of refusals would flood the log too; ef_rate_limit_refused_total carries the signal.
    @EventListener
    public void onRefused(RateLimitEvents.Refused event) {
        log.debug("RATE-LIMIT: Rule '{}' refused a call", SecurityMaskingUtils.escapeControlChars(event.ruleName()));
    }
}
