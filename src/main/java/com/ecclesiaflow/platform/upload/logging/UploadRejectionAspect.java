package com.ecclesiaflow.platform.upload.logging;

import com.ecclesiaflow.platform.upload.UploadRejectedException;
import com.ecclesiaflow.platform.upload.events.UploadEvents;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Publishes each refused upload: a refusal is a branch the sanitizer throws from, so only its exception is seen
 * from outside. {@code trySanitize} calls {@code sanitize} from within and is not advised; no module calls it.
 */
@Aspect
@RequiredArgsConstructor
public class UploadRejectionAspect {

    private final ApplicationEventPublisher events;

    @AfterThrowing(pointcut = "execution(* com.ecclesiaflow.platform.upload.image.ImageSanitizer.sanitize(..))"
            + " || execution(* com.ecclesiaflow.platform.upload.document.DocumentSanitizer.sanitizeFile(..))",
            throwing = "rejection")
    public void publishRejection(UploadRejectedException rejection) {
        try {
            events.publishEvent(new UploadEvents.Rejected(rejection.getReason()));
        } catch (RuntimeException countFailure) {
            // Advice that throws replaces the refusal: the uploader would get a 500 instead of the 400.
            rejection.addSuppressed(countFailure);
        }
    }
}
