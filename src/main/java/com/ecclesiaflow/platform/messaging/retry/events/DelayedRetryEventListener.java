package com.ecclesiaflow.platform.messaging.retry.events;

import com.ecclesiaflow.platform.redaction.LogTextSanitizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;

import java.util.Locale;

/** Queue names are the module's own configuration, logged as they are; reasons are masked. */
@Slf4j
public class DelayedRetryEventListener {

    @EventListener
    public void onRetryScheduled(DelayedRetryEvents.RetryScheduled event) {
        log.warn("EVENT-RETRY: ⚠️ Delivery on {} failed, attempt {}/{} in {} through {} - {}",
                event.queue(), event.attempt(), event.stages(), event.delay(), event.retryQueue(),
                LogTextSanitizer.sanitizeInfra(event.reason()));
    }

    @EventListener
    public void onDeadLettered(DelayedRetryEvents.DeadLettered event) {
        log.error("EVENT-RETRY: ❌ Delivery on {} dead-lettered ({}) after delayed_retries={} - {}",
                event.queue(), event.cause().name().toLowerCase(Locale.ROOT), event.retries(),
                LogTextSanitizer.sanitizeInfra(event.reason()));
    }
}
