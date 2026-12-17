package com.ecclesiaflow.platform.upload.image;

import com.ecclesiaflow.platform.upload.mediatype.MagicBytes;
import java.util.Objects;
import java.util.Set;

/**
 * Limits for one class of image upload. {@code maxInputPixels} caps the source, read from the header
 * before any decode (WebP is capped lower by {@link ImageSanitizer}); {@code maxDimension} caps the
 * output's longest side; {@code preserveTransparency} only applies to PNG; {@code minShortSide} is the
 * least the source's shorter side may measure, read from the header too, 0 for no minimum.
 */
public record ImagePolicy(
        long maxBytes,
        Set<String> allowedInputTypes,
        long maxInputPixels,
        int maxDimension,
        OutputType outputType,
        boolean preserveTransparency,
        int minShortSide) {

    public enum OutputType {
        JPEG,
        PNG
    }

    private static final long MB = 1024L * 1024L;

    /** Comfortably above a 6000×6000 photo, far below the billions of pixels a crafted bomb claims. */
    public static final long DEFAULT_MAX_INPUT_PIXELS = 40_000_000L;

    private static final Set<String> DECODABLE_IMAGE_TYPES =
            Set.of(MagicBytes.IMAGE_JPEG, MagicBytes.IMAGE_PNG, MagicBytes.IMAGE_WEBP);

    public ImagePolicy {
        Objects.requireNonNull(allowedInputTypes, "allowedInputTypes");
        Objects.requireNonNull(outputType, "outputType");
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        if (maxInputPixels <= 0) {
            throw new IllegalArgumentException("maxInputPixels must be positive");
        }
        if (maxDimension <= 0) {
            throw new IllegalArgumentException("maxDimension must be positive");
        }
        if (minShortSide < 0) {
            throw new IllegalArgumentException("minShortSide must be zero or positive");
        }
        allowedInputTypes = Set.copyOf(allowedInputTypes);
    }

    // Kept so modules built against a policy without a minimum still compile and link.
    public ImagePolicy(
            long maxBytes,
            Set<String> allowedInputTypes,
            long maxInputPixels,
            int maxDimension,
            OutputType outputType,
            boolean preserveTransparency) {
        this(maxBytes, allowedInputTypes, maxInputPixels, maxDimension, outputType, preserveTransparency, 0);
    }

    public ImagePolicy withMinShortSide(int minShortSide) {
        return new ImagePolicy(
                maxBytes, allowedInputTypes, maxInputPixels, maxDimension, outputType, preserveTransparency,
                minShortSide);
    }

    public static ImagePolicy avatar() {
        return new ImagePolicy(
                2 * MB,
                DECODABLE_IMAGE_TYPES,
                DEFAULT_MAX_INPUT_PIXELS,
                512,
                OutputType.JPEG,
                false);
    }

    public static ImagePolicy contentImage() {
        return new ImagePolicy(
                5 * MB,
                DECODABLE_IMAGE_TYPES,
                DEFAULT_MAX_INPUT_PIXELS,
                1600,
                OutputType.JPEG,
                false);
    }

    // A photographed receipt must keep its small print legible, so it keeps more pixels than a content image.
    public static ImagePolicy expenseDocumentImage() {
        return new ImagePolicy(
                10 * MB,
                DECODABLE_IMAGE_TYPES,
                DEFAULT_MAX_INPUT_PIXELS,
                2400,
                OutputType.JPEG,
                false);
    }

    public static ImagePolicy logo() {
        return new ImagePolicy(
                2 * MB,
                DECODABLE_IMAGE_TYPES,
                DEFAULT_MAX_INPUT_PIXELS,
                512,
                OutputType.PNG,
                true);
    }
}
