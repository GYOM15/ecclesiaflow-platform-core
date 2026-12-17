package com.ecclesiaflow.platform.upload.logging;

import com.ecclesiaflow.platform.upload.SanitizedUpload;
import com.ecclesiaflow.platform.upload.UploadRejectedException;
import com.ecclesiaflow.platform.upload.UploadRejectedException.Reason;
import com.ecclesiaflow.platform.upload.document.DocumentPolicy;
import com.ecclesiaflow.platform.upload.document.DocumentSanitizer;
import com.ecclesiaflow.platform.upload.events.UploadEvents;
import com.ecclesiaflow.platform.upload.image.ImageDecodeCapacityExceededException;
import com.ecclesiaflow.platform.upload.image.ImagePolicy;
import com.ecclesiaflow.platform.upload.image.ImageSanitizer;
import com.ecclesiaflow.platform.upload.mediatype.MagicBytes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.ThrowingSupplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.ApplicationEventPublisher;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class UploadRejectionAspectTest {

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    @Nested
    @DisplayName("the real sanitizers, each refusal published under its own reason")
    class RealSanitizers {

        private final ImageSanitizer images = advised(new ImageSanitizer());
        private final DocumentSanitizer files = advised(new DocumentSanitizer());

        @Test
        @DisplayName("an image of another type is unsupported_type")
        void unsupportedImage() {
            assertPublished(() -> images.sanitize(text(), ImagePolicy.avatar()), Reason.UNSUPPORTED_TYPE);
        }

        @Test
        @DisplayName("an image over the policy's byte cap is too_large")
        void tooLargeImage() throws Exception {
            ImagePolicy tiny = new ImagePolicy(16, Set.of(MagicBytes.IMAGE_PNG), 1_000_000L, 512,
                    ImagePolicy.OutputType.JPEG, false);

            assertPublished(() -> images.sanitize(png(40, 30), tiny), Reason.TOO_LARGE);
        }

        @Test
        @DisplayName("an image declaring more pixels than allowed is too_many_pixels")
        void tooManyPixels() throws Exception {
            ImagePolicy stingy = new ImagePolicy(2_000_000, Set.of(MagicBytes.IMAGE_PNG), 4L, 512,
                    ImagePolicy.OutputType.JPEG, false);

            assertPublished(() -> images.sanitize(png(40, 30), stingy), Reason.TOO_MANY_PIXELS);
        }

        @Test
        @DisplayName("no bytes at all is unreadable")
        void unreadable() {
            assertPublished(() -> images.sanitize(null, ImagePolicy.avatar()), Reason.UNREADABLE);
        }

        @Test
        @DisplayName("an image under the policy's minimum is too_small")
        void tooSmall() throws Exception {
            assertPublished(() -> images.sanitize(png(10, 10), ImagePolicy.avatar().withMinShortSide(11)),
                    Reason.TOO_SMALL);
        }

        @Test
        @DisplayName("a file of a type the policy refuses is unsupported_type")
        void unsupportedFile() throws Exception {
            assertPublished(() -> files.sanitizeFile(png(4, 4), DocumentPolicy.spreadsheetImport()),
                    Reason.UNSUPPORTED_TYPE);
        }

        @Test
        @DisplayName("a file over the policy's byte cap is too_large")
        void tooLargeFile() {
            DocumentPolicy tiny = new DocumentPolicy(4, Set.of(MagicBytes.TEXT_CSV));

            assertPublished(() -> files.sanitizeFile("a,b\n1,2\n".getBytes(StandardCharsets.UTF_8), tiny),
                    Reason.TOO_LARGE);
        }

        @Test
        @DisplayName("an accepted upload publishes nothing")
        void accepted() throws Exception {
            images.sanitize(png(40, 30), ImagePolicy.avatar());
            files.sanitizeFile("a,b\n1,2\n".getBytes(StandardCharsets.UTF_8), DocumentPolicy.spreadsheetImport());

            verifyNoInteractions(events);
        }

        private void assertPublished(ThrowingSupplier<SanitizedUpload> upload, Reason reason) {
            assertThat(catchThrowable(upload::get)).isInstanceOf(UploadRejectedException.class)
                    .extracting(e -> ((UploadRejectedException) e).getReason()).isEqualTo(reason);
            verify(events).publishEvent(new UploadEvents.Rejected(reason));
        }
    }

    @Nested
    @DisplayName("the refusal itself")
    class TheRefusal {

        @ParameterizedTest
        @EnumSource(Reason.class)
        @DisplayName("reaches the caller as the very exception the sanitizer threw, once published")
        void propagatesUntouched(Reason reason) {
            UploadRejectedException refusal = new UploadRejectedException(reason, "refused");

            assertThat(catchThrowable(() -> advised(new RefusingImageSanitizer(refusal))
                    .sanitize(new byte[1], ImagePolicy.avatar()))).isSameAs(refusal);
            assertThat(catchThrowable(() -> advised(new RefusingFileSanitizer(refusal))
                    .sanitizeFile(new byte[1], DocumentPolicy.spreadsheetImport()))).isSameAs(refusal);

            verify(events, times(2)).publishEvent(new UploadEvents.Rejected(reason));
        }

        @Test
        @DisplayName("still reaches the caller when publishing fails, the failure attached to it")
        void publishingFails() {
            UploadRejectedException refusal = new UploadRejectedException(Reason.TOO_LARGE, "refused");
            IllegalStateException listenerDown = new IllegalStateException("listener down");
            doThrow(listenerDown).when(events).publishEvent(any(Object.class));

            assertThat(catchThrowable(() -> advised(new RefusingImageSanitizer(refusal))
                    .sanitize(new byte[1], ImagePolicy.avatar()))).isSameAs(refusal);
            assertThat(refusal.getSuppressed()).containsExactly(listenerDown);
        }

        @Test
        @DisplayName("a full decode queue is not the uploader's fault and is not counted")
        void capacityIsNotARefusal() {
            ImageDecodeCapacityExceededException busy = new ImageDecodeCapacityExceededException("busy", 5);

            assertThat(catchThrowable(() -> advised(new RefusingImageSanitizer(busy))
                    .sanitize(new byte[1], ImagePolicy.avatar()))).isSameAs(busy);
            verifyNoInteractions(events);
        }
    }

    // Not final: the proxy subclasses it, as Spring does the real sanitizer.
    static class RefusingImageSanitizer extends ImageSanitizer {

        private final RuntimeException refusal;

        RefusingImageSanitizer(RuntimeException refusal) {
            this.refusal = refusal;
        }

        @Override
        public SanitizedUpload sanitize(byte[] bytes, ImagePolicy policy) {
            throw refusal;
        }
    }

    static class RefusingFileSanitizer extends DocumentSanitizer {

        private final RuntimeException refusal;

        RefusingFileSanitizer(RuntimeException refusal) {
            this.refusal = refusal;
        }

        @Override
        public SanitizedUpload sanitizeFile(byte[] bytes, DocumentPolicy policy) {
            throw refusal;
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T advised(T target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(new UploadRejectionAspect(events));
        return (T) factory.getProxy();
    }

    private static byte[] text() {
        return "not an image".getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }
}
