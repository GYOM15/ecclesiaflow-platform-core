package com.ecclesiaflow.platform.redaction;

import java.util.Arrays;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Masks one value that identifies a person or opens an account. */
public final class PiiMasker {

    static final String MASK = "****";
    private static final String EMAIL_MASK = "***";
    static final String UNKNOWN = "[UNKNOWN]";
    private static final String INVALID = "[INVALID_FORMAT]";
    private static final String URL_MASKING_ERROR = "[URL_MASKING_ERROR]";
    static final String REDACTED = "[REDACTED]";
    private static final int PHONE_VISIBLE_DIGITS = 2;

    private static final Pattern EMAIL_LIKE =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Pattern TLD = Pattern.compile("[A-Za-z]{2,63}");

    private static final Pattern JWT_LIKE =
            Pattern.compile("^[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+\\.[A-Za-z0-9\\-_]+$");

    private static final Pattern PHONE_LIKE =
            Pattern.compile("^\\+?[0-9 ()\\-.]{6,20}$");

    // Hex on either side means a longer run, not a UUID.
    private static final Pattern UUID_IN_TEXT = Pattern.compile(
            "(?<![0-9a-fA-F])[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(?![0-9a-fA-F])");

    private PiiMasker() {
    }

    /** {@code alice@church.com} → {@code a***e@***.com}. */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return UNKNOWN;

        int atIndex = email.indexOf('@');
        if (atIndex <= 0) return INVALID;

        return maskLocalPart(email.substring(0, atIndex)) + "@" + maskDomain(email.substring(atIndex + 1));
    }

    // With one or two characters, first-and-last would give the whole local part back.
    private static String maskLocalPart(String local) {
        String first = local.substring(0, local.offsetByCodePoints(0, 1));
        if (local.codePointCount(0, local.length()) <= 2) {
            return first + EMAIL_MASK;
        }
        return first + EMAIL_MASK + local.substring(local.offsetByCodePoints(local.length(), -1));
    }

    // A family or parish domain identifies a person as surely as the local part.
    private static String maskDomain(String domain) {
        int lastDot = domain.lastIndexOf('.');
        String tld = lastDot < 0 ? "" : domain.substring(lastDot + 1);
        return TLD.matcher(tld).matches() ? EMAIL_MASK + "." + tld : EMAIL_MASK;
    }

    /** Keeps a leading {@code +} and the last two digits: {@code +33612345678} → {@code +****78}. */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) return UNKNOWN;

        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return INVALID;

        String prefix = phone.strip().startsWith("+") ? "+" : "";
        if (digits.length() <= PHONE_VISIBLE_DIGITS) {
            return prefix + MASK;
        }
        return prefix + MASK + digits.substring(digits.length() - PHONE_VISIBLE_DIGITS);
    }

    /** Keeps only the length of a free-text body (chat message, prayer request...). */
    public static String maskBody(String body) {
        if (body == null) return UNKNOWN;
        return "[BODY length=" + body.length() + "]";
    }

    public static String maskUrlQueryParam(String url, String paramName) {
        if (url == null || url.isBlank()) return UNKNOWN;
        if (paramName == null || paramName.isBlank()) return "[URL]";

        try {
            int queryIndex = url.indexOf('?');
            if (queryIndex < 0) return "[URL]";

            String base = url.substring(0, queryIndex);
            String query = url.substring(queryIndex + 1);

            String[] params = query.split("&");
            StringBuilder masked = new StringBuilder();
            for (String param : params) {
                if (!masked.isEmpty()) masked.append("&");
                int eq = param.indexOf('=');
                if (eq < 0) {
                    masked.append(param);
                    continue;
                }
                String key = param.substring(0, eq);
                masked.append(key).append("=");
                masked.append(key.equals(paramName) ? MASK : REDACTED);
            }
            return base + "?" + masked;
        } catch (Exception e) {
            return URL_MASKING_ERROR;
        }
    }

    public static String maskConfirmationLink(String link) {
        return maskUrlQueryParam(link, "token");
    }

    public static String maskId(Object id) {
        if (id == null) return UNKNOWN;
        String s = String.valueOf(id);
        if (s.isBlank()) return UNKNOWN;
        if (looksLikeUuid(s)) {
            return s.substring(0, 8) + "********";
        }
        if (s.length() <= 8) return "********";
        return s.substring(0, 8) + "********";
    }

    public static String maskIdsInText(String text) {
        if (text == null) return null;
        return UUID_IN_TEXT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(maskId(m.group())));
    }

    public static String maskArgs(Object[] args) {
        if (args == null) return "[]";
        String[] masked = new String[args.length];
        for (int i = 0; i < args.length; i++) {
            masked[i] = maskAny(args[i]);
        }
        return Arrays.toString(masked);
    }

    /**
     * Deny by default: unrecognised text is redacted, since a password, a name or an address looks like any
     * other text. Only numbers, booleans and enum constants print as is; other objects show their type.
     */
    public static String maskAny(Object value) {
        if (value == null) return UNKNOWN;
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        if (value instanceof Enum<?> constant) return constant.name();
        if (value instanceof UUID) return maskId(value);
        if (!(value instanceof CharSequence)) return typeLabel(value);

        String raw = value.toString();
        if (raw.isBlank()) return UNKNOWN;

        if (EMAIL_LIKE.matcher(raw).matches()) {
            return maskEmail(raw);
        }
        if (JWT_LIKE.matcher(raw).matches()) {
            return REDACTED;
        }
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return raw.contains("token=") ? maskUrlQueryParam(raw, "token") : "[URL]";
        }
        if (raw.regionMatches(true, 0, "bearer ", 0, 7)) {
            return "Bearer " + MASK;
        }
        if (looksLikeUuid(raw)) {
            return maskId(raw);
        }
        if (PHONE_LIKE.matcher(raw).matches()) {
            return maskPhone(raw);
        }
        return REDACTED;
    }

    private static String typeLabel(Object value) {
        String name = value.getClass().getSimpleName();
        return "[" + (name.isEmpty() ? "Object" : name) + "]";
    }

    private static boolean looksLikeUuid(String s) {
        try {
            UUID.fromString(s);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }
}
