package com.ecclesiaflow.platform.upload.document;

import com.ecclesiaflow.platform.upload.mediatype.MagicBytes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentPolicyTest {

    @Test
    @DisplayName("a size cap of zero or less is refused")
    void refusesANonPositiveCap() {
        assertThatThrownBy(() -> new DocumentPolicy(0, Set.of(MagicBytes.TEXT_CSV)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxBytes");
    }

    @Test
    @DisplayName("the spreadsheet import takes CSV and XLSX, up to 5 MB")
    void spreadsheetImport() {
        DocumentPolicy policy = DocumentPolicy.spreadsheetImport();

        assertThat(policy.allowedTypes()).containsExactlyInAnyOrder(MagicBytes.TEXT_CSV, MagicBytes.XLSX);
        assertThat(policy.maxBytes()).isEqualTo(5L * 1024 * 1024);
    }

    @Test
    @DisplayName("an expense document is a PDF or a photo, up to 10 MB")
    void expenseDocument() {
        DocumentPolicy policy = DocumentPolicy.expenseDocument();

        assertThat(policy.allowedTypes()).containsExactlyInAnyOrder(
                MagicBytes.APPLICATION_PDF, MagicBytes.IMAGE_JPEG, MagicBytes.IMAGE_PNG, MagicBytes.IMAGE_WEBP);
        assertThat(policy.maxBytes()).isEqualTo(10L * 1024 * 1024);
    }
}
