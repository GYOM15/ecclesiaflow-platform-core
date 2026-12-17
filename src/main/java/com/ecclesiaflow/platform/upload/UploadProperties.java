package com.ecclesiaflow.platform.upload;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Binds {@code ecclesiaflow.platform.upload.*}. The defaults suit a 384 MB, one-CPU
 * container; an instance with more heap and CPUs can allow more decodes at once.
 */
@ConfigurationProperties(prefix = "ecclesiaflow.platform.upload")
public class UploadProperties {

    private final Image image = new Image();

    public Image getImage() {
        return image;
    }

    /** Limits on image decoding, shared by every upload this instance sanitizes. */
    public static class Image {

        /**
         * A WebP at its cap holds about 90 MB, so two decodes would take nearly two thirds of the 288 MB heap of a
         * 384 MB container; with one CPU per container a second slot adds risk, not throughput.
         */
        public static final int DEFAULT_MAX_CONCURRENT_DECODES = 1;

        /** Covers a few large decodes queued ahead and stays well inside the 20 s the web front end allows. */
        public static final Duration DEFAULT_DECODE_WAIT = Duration.ofSeconds(5);

        private int maxConcurrentDecodes = DEFAULT_MAX_CONCURRENT_DECODES;

        /** How long an upload waits for a decode slot before it is refused; zero refuses at once. */
        private Duration decodeWait = DEFAULT_DECODE_WAIT;

        public int getMaxConcurrentDecodes() {
            return maxConcurrentDecodes;
        }

        public void setMaxConcurrentDecodes(int maxConcurrentDecodes) {
            this.maxConcurrentDecodes = maxConcurrentDecodes;
        }

        public Duration getDecodeWait() {
            return decodeWait;
        }

        public void setDecodeWait(Duration decodeWait) {
            this.decodeWait = decodeWait;
        }
    }
}
