package com.ecclesiaflow.platform.upload.document;

import com.ecclesiaflow.platform.upload.mediatype.MagicBytes;
import java.util.Objects;
import java.util.Set;

public record DocumentPolicy(long maxBytes, Set<String> allowedTypes) {

    private static final long MB = 1024L * 1024L;

    public DocumentPolicy {
        Objects.requireNonNull(allowedTypes, "allowedTypes");
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        allowedTypes = Set.copyOf(allowedTypes);
    }

    public static DocumentPolicy spreadsheetImport() {
        return new DocumentPolicy(5 * MB, Set.of(MagicBytes.TEXT_CSV, MagicBytes.XLSX));
    }

    /** An invoice or a receipt of purchase: scanned to PDF or photographed. */
    public static DocumentPolicy expenseDocument() {
        return new DocumentPolicy(10 * MB, Set.of(
                MagicBytes.APPLICATION_PDF, MagicBytes.IMAGE_JPEG, MagicBytes.IMAGE_PNG, MagicBytes.IMAGE_WEBP));
    }
}
