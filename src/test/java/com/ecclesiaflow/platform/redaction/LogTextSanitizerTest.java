package com.ecclesiaflow.platform.redaction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LogTextSanitizerTest {

    @Nested
    @DisplayName("sanitizeInfra / rootMessage")
    class Sanitize {
        @Test
        void stripsUrlsHostsPorts() {
            String msg = "Connect failed to https://example.com/api host db.example.com:5432";
            assertThat(LogTextSanitizer.sanitizeInfra(msg)).contains("[URL]").contains("[HOST:PORT]");
        }

        @Test
        void passesThroughNullOrBlank() {
            assertThat(LogTextSanitizer.sanitizeInfra(null)).isNull();
            assertThat(LogTextSanitizer.sanitizeInfra("")).isEmpty();
        }

        @Test
        void rootMessageUnwrapsCauses() {
            Throwable root = new IllegalStateException("Boom at https://x.com");
            Throwable wrapper = new RuntimeException("wrap", root);
            assertThat(LogTextSanitizer.rootMessage(wrapper)).contains("[URL]");
        }

        @Test
        void rootMessageHandlesNull() {
            assertThat(LogTextSanitizer.rootMessage(null)).isEqualTo("[NO_ERROR]");
        }

        @Test
        void rootMessageFallsBackToClassName() {
            assertThat(LogTextSanitizer.rootMessage(new IllegalStateException()))
                    .isEqualTo("IllegalStateException");
        }

        @Test
        @DisplayName("F053: a long message costs milliseconds, not minutes")
        void aLongMessageIsBoundedBeforeThePatternsRun() {
            // The host patterns backtrack quadratically on long [a-zA-Z0-9._-] runs (64 KB took 41 s of CPU),
            // and anyone who can lengthen a driver's message would hold a thread for minutes.
            String hostile = "a".repeat(64 * 1024);

            long start = System.nanoTime();
            String masked = LogTextSanitizer.sanitizeInfra(hostile);
            long millis = (System.nanoTime() - start) / 1_000_000;

            assertThat(millis).as("64 KB took %d ms", millis).isLessThan(250L);
            // Bounded, and visibly so.
            assertThat(masked).hasSizeLessThanOrEqualTo(512 + 3).endsWith("...");
        }

        @Test
        @DisplayName("F053: the truncation does not cost the masking")
        void theMaskingStillHappensWithinTheBound() {
            String msg = "Connection to db.internal:5432 refused, see https://x.example/y";

            String masked = LogTextSanitizer.sanitizeInfra(msg);

            assertThat(masked).contains("[URL]").contains("[HOST:PORT]")
                    .doesNotContain("db.internal").doesNotContain("x.example");
        }

        @Test
        @DisplayName("F053: a bare domain is still masked — the pattern was NOT rewritten")
        void aBareDomainIsStillMasked() {
            // A possessive host pattern stops matching api.example.com (the middle group swallows the last
            // label), and a masker that quietly stops masking is worse: only the length is bounded.
            assertThat(LogTextSanitizer.sanitizeInfra("DNS lookup failed for api.example.com"))
                    .isEqualTo("DNS lookup failed for [HOST]");
        }

    }

    @Nested
    @DisplayName("sanitizeInfra - personal data inside exception messages")
    class SanitizePersonalData {

        @Test
        @DisplayName("a Postgres unique violation does not leak the email")
        void postgresDuplicateKey() {
            String msg = "ERROR: duplicate key value violates unique constraint \"uk_member_email\"\n"
                    + "  Detail: Key (email)=(alicemartin@church.com) already exists.";

            assertThat(LogTextSanitizer.sanitizeInfra(msg))
                    .doesNotContain("alicemartin")
                    .contains("uk_member_email").contains("already exists");
        }

        @Test
        @DisplayName("an email inside a message gets the same mask as maskEmail, domain included")
        void emailInTextIsMaskedLikeMaskEmail() {
            String msg = "Detail: Key (email)=(alicemartin@famille-martin.fr) already exists.";

            assertThat(LogTextSanitizer.sanitizeInfra(msg))
                    .isEqualTo("Detail: Key (email)=(a***n@***.fr) already exists.");
        }

        @Test
        @DisplayName("quotes and punctuation around an email stay outside its mask")
        void punctuationAroundAnEmailIsKept() {
            assertThat(LogTextSanitizer.sanitizeInfra("Email 'bobleroy@famille-leroy.fr' is already registered"))
                    .isEqualTo("Email 'b***y@***.fr' is already registered");
            assertThat(LogTextSanitizer.sanitizeInfra("550 5.1.1 <jdupont@gmail.com>: rejected"))
                    .isEqualTo("550 5.1.1 <j***t@***.com>: rejected");
            assertThat(LogTextSanitizer.sanitizeInfra("Write to alice@church.com."))
                    .isEqualTo("Write to a***e@***.com.");
        }

        @Test
        @DisplayName("a letter outside the BMP at the edge of an address is part of it, not punctuation")
        void supplementaryLetterAtTheEdge() {
            assertThat(LogTextSanitizer.sanitizeInfra("from 𝐀lice@church.com"))
                    .isEqualTo("from 𝐀***e@***.com");
        }

        @Test
        @DisplayName("an address with no local part still loses its domain")
        void noLocalPart() {
            assertThat(LogTextSanitizer.sanitizeInfra("Rejected '@famille-leroy.fr'"))
                    .isEqualTo("Rejected '[INVALID_FORMAT]'");
        }

        @Test
        @DisplayName("an address whose domain is only punctuation keeps the punctuation outside the mask")
        void punctuationOnlyDomain() {
            assertThat(LogTextSanitizer.sanitizeInfra("Unknown recipient alice@..."))
                    .isEqualTo("Unknown recipient a***e@***...");
        }

        @Test
        @DisplayName("credentials written as user:password@host lose both the password and the host")
        void credentialsBeforeAHost() {
            assertThat(LogTextSanitizer.sanitizeInfra("auth failed for default:hunter2@cache.internal:6379"))
                    .doesNotContain("hunter2").doesNotContain("cache").doesNotContain("6379");
        }

        @Test
        @DisplayName("an SMTP rejection does not leak the recipient")
        void smtpRecipientRejected() {
            String msg = "550 5.1.1 <jdupont@gmail.com>: Recipient address rejected: User unknown";

            assertThat(LogTextSanitizer.sanitizeInfra(msg))
                    .doesNotContain("jdupont")
                    .contains("Recipient address rejected");
        }

        @Test
        @DisplayName("a quoted email is masked too")
        void quotedEmail() {
            assertThat(LogTextSanitizer.sanitizeInfra("Email 'bobleroy@example.org' is already registered"))
                    .doesNotContain("bobleroy")
                    .contains("is already registered");
        }

        @Test
        @DisplayName("an E.164 phone number is masked")
        void e164Phone() {
            assertThat(LogTextSanitizer.sanitizeInfra("The 'To' number +33612345678 is not a valid phone number."))
                    .doesNotContain("33612345678")
                    .contains("+****78");
        }

        @Test
        @DisplayName("a bearer token is masked")
        void bearerToken() {
            assertThat(LogTextSanitizer.sanitizeInfra("Rejected header Authorization: Bearer abc123.def-456_ghi"))
                    .doesNotContain("abc123").doesNotContain("ghi")
                    .contains("Bearer ****");
        }

        @Test
        @DisplayName("a JWT is redacted")
        void jwt() {
            String msg = "JWT expired: " + String.join(".", "eyJhbGciOiJSUzI1NiJ9", "eyJzdWIiOiIxMjM0In0", "c2ln-bmF0_dXJl1");

            assertThat(LogTextSanitizer.sanitizeInfra(msg))
                    .doesNotContain("eyJ").doesNotContain("c2ln")
                    .contains("[REDACTED]");
        }
    }

    @Nested
    @DisplayName("sanitizeInfra - infrastructure addresses")
    class SanitizeInfrastructure {

        @Test
        @DisplayName("an unresolved socket address hides the host name")
        void unresolvedSocketAddress() {
            assertThat(LogTextSanitizer.sanitizeInfra("Unable to connect to redis/<unresolved>:6379"))
                    .isEqualTo("Unable to connect to [HOST:PORT]");
        }

        @Test
        @DisplayName("a resolved socket address hides both the name and the IP")
        void resolvedSocketAddress() {
            assertThat(LogTextSanitizer.sanitizeInfra("Connection refused: keycloak/172.18.0.3:8080"))
                    .isEqualTo("Connection refused: [HOST:PORT]");
        }

        @Test
        @DisplayName("a quoted URL is removed without its closing quote")
        void quotedUrl() {
            assertThat(LogTextSanitizer.sanitizeInfra("I/O error on GET request for \"http://kc:8080/certs\": refused"))
                    .isEqualTo("I/O error on GET request for \"[URL]\": refused");
        }

        @Test
        @DisplayName("a non-HTTP URI with credentials is removed whole")
        void credentialUri() {
            assertThat(LogTextSanitizer.sanitizeInfra("Cannot connect to redis://default:hunter2@cache.internal:6379/0"))
                    .doesNotContain("hunter2").doesNotContain("cache.internal")
                    .isEqualTo("Cannot connect to [URL]");
        }
    }

    @Nested
    @DisplayName("escapeControlChars")
    class EscapeControlChars {

        @Test
        @DisplayName("CR, LF and tab are written as their escapes: no new line can start")
        void escapesLineBreaksAndTab() {
            assertThat(LogTextSanitizer.escapeControlChars("auth.v1\r\nINFO forged\tline"))
                    .isEqualTo("auth.v1\\r\\nINFO forged\\tline");
        }

        @Test
        @DisplayName("other controls, such as an ANSI escape or NEL, become \\uXXXX")
        void escapesOtherControls() {
            assertThat(LogTextSanitizer.escapeControlChars("a\u001b[2Kb\u0085c\u0000"))
                    .isEqualTo("a\\u001B[2Kb\\u0085c\\u0000");
        }

        @Test
        @DisplayName("Unicode line and paragraph separators are escaped")
        void escapesUnicodeSeparators() {
            assertThat(LogTextSanitizer.escapeControlChars("a\u2028b\u2029c"))
                    .isEqualTo("a\\u2028b\\u2029c");
        }

        @Test
        @DisplayName("invisible format characters that disguise a line are escaped, outside the BMP too")
        void escapesFormatCharacters() {
            assertThat(LogTextSanitizer.escapeControlChars("ok\u202Edetaerc"))
                    .isEqualTo("ok\\u202Edetaerc");
            assertThat(LogTextSanitizer.escapeControlChars("x" + new String(Character.toChars(0xE0041))))
                    .isEqualTo("x\\uDB40\\uDC41");
        }

        @Test
        @DisplayName("a backslash is doubled, so a literal \\n never reads as an escaped line break")
        void escapesBackslash() {
            assertThat(LogTextSanitizer.escapeControlChars("auth.v1\\nINFO forged"))
                    .isEqualTo("auth.v1\\\\nINFO forged");
            assertThat(LogTextSanitizer.escapeControlChars("a\\\nb"))
                    .as("a real line break after a backslash stays distinguishable")
                    .isEqualTo("a\\\\\\nb");
        }

        @Test
        @DisplayName("printable text, accents and emoji included, is returned as is")
        void keepsPrintableText() {
            String plain = "église.membre-créé.v1 \uD83D\uDE4F";

            assertThat(LogTextSanitizer.escapeControlChars(plain)).isSameAs(plain);
        }

        @Test
        @DisplayName("null stays null")
        void passesNullThrough() {
            assertThat(LogTextSanitizer.escapeControlChars(null)).isNull();
        }
    }

    @Nested
    @DisplayName("abbreviate")
    class Abbreviate {
        @Test
        void truncatesLongStrings() {
            assertThat(LogTextSanitizer.abbreviate("hello world", 5)).isEqualTo("hello...");
        }

        @Test
        void keepsShortStrings() {
            assertThat(LogTextSanitizer.abbreviate("hi", 10)).isEqualTo("hi");
        }

        @Test
        void handlesNull() {
            assertThat(LogTextSanitizer.abbreviate(null, 10)).isEqualTo("[UNKNOWN]");
        }
    }
}
