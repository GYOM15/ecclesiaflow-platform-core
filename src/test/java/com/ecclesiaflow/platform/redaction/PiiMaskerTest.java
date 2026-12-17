package com.ecclesiaflow.platform.redaction;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PiiMaskerTest {

    @Nested
    @DisplayName("maskEmail")
    class MaskEmail {
        @Test
        @DisplayName("keeps the first and last letter of the local part and only the TLD of the domain")
        void masksLocalPartAndDomain() {
            assertThat(PiiMasker.maskEmail("alice@church.com")).isEqualTo("a***e@***.com");
        }

        @Test
        @DisplayName("a family domain names a person: nothing of it survives but the TLD")
        void masksAFamilyDomain() {
            assertThat(PiiMasker.maskEmail("jean@dupont-famille.fr"))
                    .isEqualTo("j***n@***.fr")
                    .doesNotContain("dupont");
        }

        @Test
        @DisplayName("subdomains are masked with the rest of the domain")
        void masksSubdomains() {
            assertThat(PiiMasker.maskEmail("alice@mail.eglise-saint-paul.org"))
                    .isEqualTo("a***e@***.org");
        }

        @Test
        @DisplayName("a local part of one or two characters keeps only its first one")
        void masksShortLocalPart() {
            assertThat(PiiMasker.maskEmail("ab@x.com")).isEqualTo("a***@***.com");
            assertThat(PiiMasker.maskEmail("a@x.com")).isEqualTo("a***@***.com");
        }

        @Test
        @DisplayName("a domain without a letters-only TLD is masked whole")
        void masksADomainWithoutTld() {
            assertThat(PiiMasker.maskEmail("alice@localhost")).isEqualTo("a***e@***");
            assertThat(PiiMasker.maskEmail("alice@[10.0.0.7]")).isEqualTo("a***e@***");
            assertThat(PiiMasker.maskEmail("alice@")).isEqualTo("a***e@***");
        }

        @Test
        @DisplayName("a character outside the BMP is kept whole, never split in half")
        void keepsSupplementaryCharactersWhole() {
            assertThat(PiiMasker.maskEmail("\uD835\uDC00lice\uD835\uDC01@x.com"))
                    .isEqualTo("\uD835\uDC00***\uD835\uDC01@***.com");
        }

        @Test
        void returnsUnknownOnNullOrBlank() {
            assertThat(PiiMasker.maskEmail(null)).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskEmail("")).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskEmail("   ")).isEqualTo("[UNKNOWN]");
        }

        @Test
        void returnsInvalidWhenNoAt() {
            assertThat(PiiMasker.maskEmail("noatsign")).isEqualTo("[INVALID_FORMAT]");
        }

        @Test
        void returnsInvalidWhenAtIsFirstChar() {
            assertThat(PiiMasker.maskEmail("@only.com")).isEqualTo("[INVALID_FORMAT]");
        }
    }

    @Nested
    @DisplayName("maskUrlQueryParam")
    class MaskUrlQueryParam {
        @Test
        void masksTargetParamAndRedactsOthers() {
            assertThat(PiiMasker.maskUrlQueryParam("https://x.com/api?token=abc&id=42", "token"))
                    .isEqualTo("https://x.com/api?token=****&id=[REDACTED]");
        }

        @Test
        void handlesUrlWithoutQueryString() {
            assertThat(PiiMasker.maskUrlQueryParam("https://x.com/api", "token")).isEqualTo("[URL]");
        }

        @Test
        void handlesParamWithoutEquals() {
            assertThat(PiiMasker.maskUrlQueryParam("https://x.com/api?flag", "token"))
                    .isEqualTo("https://x.com/api?flag");
        }

        @Test
        void returnsUnknownOnNullOrBlankUrl() {
            assertThat(PiiMasker.maskUrlQueryParam(null, "token")).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskUrlQueryParam("", "token")).isEqualTo("[UNKNOWN]");
        }

        @Test
        void returnsUrlPlaceholderOnBlankParamName() {
            assertThat(PiiMasker.maskUrlQueryParam("https://x.com/api?token=abc", null))
                    .isEqualTo("[URL]");
        }

        @Test
        void maskConfirmationLinkDelegatesToMaskUrlQueryParam() {
            assertThat(PiiMasker.maskConfirmationLink("https://x.com/confirm?token=abc&u=42"))
                    .isEqualTo("https://x.com/confirm?token=****&u=[REDACTED]");
        }
    }

    @Nested
    @DisplayName("maskId")
    class MaskId {
        @Test
        void masksUuid() {
            String id = UUID.randomUUID().toString();
            String masked = PiiMasker.maskId(id);
            assertThat(masked).startsWith(id.substring(0, 8)).endsWith("********");
        }

        @Test
        void masksShortIdAsStars() {
            assertThat(PiiMasker.maskId("abc")).isEqualTo("********");
        }

        @Test
        void masksLongNonUuidIdKeepingFirstEight() {
            assertThat(PiiMasker.maskId("1234567890")).isEqualTo("12345678********");
        }

        @Test
        void returnsUnknownOnNullOrBlank() {
            assertThat(PiiMasker.maskId(null)).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskId(" ")).isEqualTo("[UNKNOWN]");
        }
    }

    @Nested
    @DisplayName("maskAny / maskArgs")
    class MaskAny {
        @Test
        void detectsEmail() {
            assertThat(PiiMasker.maskAny("alice@church.com")).isEqualTo("a***e@***.com");
        }

        @Test
        void redactsJwtLookingValue() {
            assertThat(PiiMasker.maskAny("AAAA.BBBB.CCCC")).isEqualTo("[REDACTED]");
        }

        @Test
        void masksUrlWithToken() {
            assertThat(PiiMasker.maskAny("https://x.com/api?token=secret")).contains("token=****");
        }

        @Test
        void redactsBearer() {
            assertThat(PiiMasker.maskAny("Bearer abcdef")).isEqualTo("Bearer ****");
        }

        @Test
        @DisplayName("an unclassified string is redacted, whatever its length")
        void redactsUnclassifiedString() {
            assertThat(PiiMasker.maskAny("a".repeat(150))).isEqualTo("[REDACTED]");
            assertThat(PiiMasker.maskAny("short")).isEqualTo("[REDACTED]");
        }

        @Test
        @DisplayName("a password never reaches the log")
        void redactsPassword() {
            assertThat(PiiMasker.maskAny("correct-horse-battery-staple")).isEqualTo("[REDACTED]");
        }

        @Test
        @DisplayName("a person's name never reaches the log")
        void redactsName() {
            assertThat(PiiMasker.maskAny("Jean Dupont")).isEqualTo("[REDACTED]");
        }

        @Test
        @DisplayName("a phone number is masked down to its last two digits")
        void masksPhone() {
            assertThat(PiiMasker.maskAny("+33 6 12 34 56 78")).isEqualTo("+****78");
            assertThat(PiiMasker.maskAny("0612345678")).isEqualTo("****78");
        }

        @Test
        @DisplayName("a UUID is masked like an id, as a string or as a UUID")
        void masksUuid() {
            UUID id = UUID.fromString("3f2b1c4d-0000-4000-8000-000000000001");
            assertThat(PiiMasker.maskAny(id)).isEqualTo("3f2b1c4d********");
            assertThat(PiiMasker.maskAny(id.toString())).isEqualTo("3f2b1c4d********");
        }

        @Test
        @DisplayName("numbers, booleans and enum constants are kept: they carry no personal data")
        void keepsWhitelistedTypes() {
            assertThat(PiiMasker.maskAny(42)).isEqualTo("42");
            assertThat(PiiMasker.maskAny(7L)).isEqualTo("7");
            assertThat(PiiMasker.maskAny(true)).isEqualTo("true");
            assertThat(PiiMasker.maskAny(java.time.DayOfWeek.MONDAY)).isEqualTo("MONDAY");
        }

        @Test
        @DisplayName("any other object shows its type, never its toString")
        void showsOnlyTheTypeOfOtherObjects() {
            record Credentials(String email, String password) { }

            String masked = PiiMasker.maskAny(new Credentials("alice@church.com", "s3cret"));

            assertThat(masked).isEqualTo("[Credentials]");
        }

        @Test
        @DisplayName("an anonymous object has no type name to show")
        void labelsAnAnonymousObject() {
            Object anonymous = new Object() {
                @Override
                public String toString() {
                    return "alice@church.com";
                }
            };

            assertThat(PiiMasker.maskAny(anonymous)).isEqualTo("[Object]");
        }

        @Test
        @DisplayName("maskArgs lets no password, phone or name through")
        void maskArgsLeaksNothing() {
            Object[] args = { "s3cr3t-Passw0rd", "+33612345678", "Jean Dupont", 7 };

            String result = PiiMasker.maskArgs(args);

            assertThat(result)
                    .doesNotContain("s3cr3t").doesNotContain("33612345678").doesNotContain("Dupont")
                    .contains("7");
        }

        @Test
        void returnsUnknownOnNullOrBlank() {
            assertThat(PiiMasker.maskAny(null)).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskAny("   ")).isEqualTo("[UNKNOWN]");
        }

        @Test
        void maskArgsHandlesNullAndDispatches() {
            assertThat(PiiMasker.maskArgs(null)).isEqualTo("[]");
            Object[] args = { "alice@x.com", "Bearer abc", null };
            String result = PiiMasker.maskArgs(args);
            assertThat(result).contains("a***e@***.com").contains("Bearer ****").contains("[UNKNOWN]");
        }

        @Test
        void returnsUrlPlaceholderForNonTokenUrl() {
            assertThat(PiiMasker.maskAny("http://x.com/api")).isEqualTo("[URL]");
        }
    }

    @Nested
    @DisplayName("maskIdsInText")
    class MaskIdsInText {

        private static final String ID = "123e4567-e89b-12d3-a456-426614174000";

        @Test
        @DisplayName("a UUID inside an exception message keeps only what maskId keeps")
        void rootMessageMasksTheId() {
            Throwable error = new IllegalStateException("Member " + ID + " not found");

            assertThat(LogTextSanitizer.rootMessage(error)).isEqualTo("Member 123e4567******** not found");
        }

        @Test
        @DisplayName("every UUID of the text is masked, in either case")
        void masksEveryId() {
            String text = "Church " + ID + " has no member 3F2B1C4D-0000-4000-8000-000000000001.";

            assertThat(PiiMasker.maskIdsInText(text))
                    .isEqualTo("Church 123e4567******** has no member 3F2B1C4D********.");
        }

        @Test
        @DisplayName("a database key detail loses the id between its parentheses")
        void masksKeyDetail() {
            assertThat(LogTextSanitizer.sanitizeInfra("Key (id)=(" + ID + ") already exists."))
                    .isEqualTo("Key (id)=(123e4567********) already exists.");
        }

        @Test
        @DisplayName("an object key is masked as an id, not taken for a host name")
        void objectKeyMaskedBeforeHostPatterns() {
            assertThat(LogTextSanitizer.sanitizeInfra("No object at images/" + ID + ".png"))
                    .isEqualTo("No object at images/123e4567********.png");
        }

        @Test
        @DisplayName("a hex run longer than a UUID is not taken for one")
        void longerHexRunUntouched() {
            String digest = "0" + ID + "f";

            assertThat(PiiMasker.maskIdsInText("digest " + digest)).isEqualTo("digest " + digest);
        }

        @Test
        @DisplayName("text without a UUID is returned as is, null included")
        void textWithoutIdUnchanged() {
            assertThat(PiiMasker.maskIdsInText("Connection refused")).isEqualTo("Connection refused");
            assertThat(PiiMasker.maskIdsInText(null)).isNull();
        }
    }

    @Nested
    @DisplayName("maskPhone")
    class MaskPhone {

        @Test
        @DisplayName("keeps the leading plus and the last two digits")
        void keepsPlusAndLastTwoDigits() {
            assertThat(PiiMasker.maskPhone("+33612345678")).isEqualTo("+****78");
            assertThat(PiiMasker.maskPhone("+33 6 12 34 56 78")).isEqualTo("+****78");
            assertThat(PiiMasker.maskPhone("06.12.34.56.78")).isEqualTo("****78");
        }

        @Test
        @DisplayName("a number too short to keep any digit is fully masked")
        void masksVeryShortNumber() {
            assertThat(PiiMasker.maskPhone("+1")).isEqualTo("+****");
        }

        @Test
        @DisplayName("null, blank and digitless input")
        void handlesDegenerateInput() {
            assertThat(PiiMasker.maskPhone(null)).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskPhone("  ")).isEqualTo("[UNKNOWN]");
            assertThat(PiiMasker.maskPhone("n/a")).isEqualTo("[INVALID_FORMAT]");
        }
    }

    @Nested
    @DisplayName("maskBody")
    class MaskBody {

        @Test
        @DisplayName("keeps only the length of a message body")
        void keepsOnlyTheLength() {
            assertThat(PiiMasker.maskBody("Prière pour Jean")).isEqualTo("[BODY length=16]");
        }

        @Test
        @DisplayName("null body")
        void handlesNull() {
            assertThat(PiiMasker.maskBody(null)).isEqualTo("[UNKNOWN]");
        }
    }
}
