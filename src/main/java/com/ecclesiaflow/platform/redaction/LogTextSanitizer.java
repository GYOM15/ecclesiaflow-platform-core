package com.ecclesiaflow.platform.redaction;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes a text safe to log: no personal data, no address of the infrastructure, no forged line. */
public final class LogTextSanitizer {

    // Lookbehinds anchor matches at token starts: linear backtracking, and no match starting mid-word.
    private static final Pattern BEARER_IN_TEXT =
            Pattern.compile("(?i)\\bbearer\\s+[A-Za-z0-9._~+/=-]{8,}");
    private static final Pattern JWT_IN_TEXT =
            Pattern.compile("\\beyJ[A-Za-z0-9_-]*(?:\\.[A-Za-z0-9_-]*)+");
    private static final Pattern URI_IN_TEXT =
            Pattern.compile("\\b[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s\"'<>]+");
    private static final Pattern EMAIL_IN_TEXT =
            Pattern.compile("(?<![^\\s@()<>])[^\\s@()<>]+@[^\\s@()<>]+");
    private static final Pattern E164_IN_TEXT =
            Pattern.compile("(?<![\\w+])\\+\\d{8,15}(?!\\d)");
    // InetSocketAddress.toString(): "redis/<unresolved>:6379", "keycloak/172.18.0.3:8080".
    private static final Pattern SOCKET_ADDRESS_IN_TEXT =
            Pattern.compile("(?<![a-zA-Z0-9._-])[a-zA-Z0-9._-]*/(?:<unresolved>|[0-9a-fA-F.:]+):\\d{2,5}(?!\\d)");
    private static final Pattern HOST_PORT_IN_TEXT =
            Pattern.compile("[a-zA-Z0-9._-]+:\\d{2,5}");
    private static final Pattern HOST_IN_TEXT =
            Pattern.compile("(?<![a-zA-Z0-9._-])[a-zA-Z0-9._-]+\\.[a-zA-Z]{2,}(?![a-zA-Z0-9._-])");

    private LogTextSanitizer() {
    }

    public static String rootMessage(Throwable t) {
        if (t == null) return "[NO_ERROR]";
        Throwable cur = t;
        while (cur.getCause() != null) cur = cur.getCause();
        String msg = cur.getMessage();
        return (msg != null && !msg.isBlank())
                ? sanitizeInfra(msg)
                : cur.getClass().getSimpleName();
    }

    // Bounded before the patterns run: the input comes from drivers and remote
    // services, and an attacker-lengthened message must not cost minutes of regex.
    private static final int MAX_INFRA_MESSAGE = 512;

    /**
     * Strips what an exception message may carry from the infrastructure or about
     * a person: bearer tokens and JWTs, URIs of any scheme, emails, E.164 phone
     * numbers, UUIDs, socket addresses, {@code host:port} and bare host names.
     */
    public static String sanitizeInfra(String msg) {
        if (msg == null || msg.isBlank()) return msg;
        String s = abbreviate(msg, MAX_INFRA_MESSAGE);
        s = BEARER_IN_TEXT.matcher(s).replaceAll("Bearer " + PiiMasker.MASK);
        s = JWT_IN_TEXT.matcher(s).replaceAll(Matcher.quoteReplacement(PiiMasker.REDACTED));
        s = URI_IN_TEXT.matcher(s).replaceAll(Matcher.quoteReplacement("[URL]"));
        s = EMAIL_IN_TEXT.matcher(s).replaceAll(m -> Matcher.quoteReplacement(maskEmailInText(m.group())));
        s = E164_IN_TEXT.matcher(s).replaceAll(m -> Matcher.quoteReplacement(PiiMasker.maskPhone(m.group())));
        // Before the host patterns, which would read an object key such as "images/<uuid>.png" as a host.
        s = PiiMasker.maskIdsInText(s);
        s = SOCKET_ADDRESS_IN_TEXT.matcher(s).replaceAll(Matcher.quoteReplacement("[HOST:PORT]"));
        s = HOST_PORT_IN_TEXT.matcher(s).replaceAll(Matcher.quoteReplacement("[HOST:PORT]"));
        s = HOST_IN_TEXT.matcher(s).replaceAll(Matcher.quoteReplacement("[HOST]"));
        return s;
    }

    /**
     * Escapes what would let an untrusted value forge or disguise a log line:
     * {@code "a\r\nb"} → {@code "a\\r\\nb"}, other controls, line and paragraph
     * separators and invisible format characters → {@code \\uXXXX}. A backslash is
     * doubled, so an escape in the log always means the value held that control.
     */
    public static String escapeControlChars(String value) {
        if (value == null || value.codePoints().noneMatch(LogTextSanitizer::needsEscape)) return value;

        StringBuilder escaped = new StringBuilder(value.length() + 16);
        value.codePoints().forEach(cp -> appendEscaped(escaped, cp));
        return escaped.toString();
    }

    private static void appendEscaped(StringBuilder out, int cp) {
        if (!needsEscape(cp)) {
            out.appendCodePoint(cp);
            return;
        }
        switch (cp) {
            case '\\' -> out.append("\\\\");
            case '\r' -> out.append("\\r");
            case '\n' -> out.append("\\n");
            case '\t' -> out.append("\\t");
            default -> {
                for (char unit : Character.toChars(cp)) out.append(String.format("\\u%04X", (int) unit));
            }
        }
    }

    private static boolean needsEscape(int cp) {
        return cp == '\\' || isLogControl(cp);
    }

    // Line breaks start a forged line; the other controls and the format
    // characters (bidi overrides, tags) rewrite how the real one reads.
    private static boolean isLogControl(int cp) {
        int type = Character.getType(cp);
        return type == Character.CONTROL || type == Character.FORMAT
                || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR;
    }

    public static String abbreviate(String s, int max) {
        if (s == null) return PiiMasker.UNKNOWN;
        if (s.length() <= max) return s;
        return s.substring(0, max) + "...";
    }

    // The text match can take in the quotes or punctuation around an address;
    // they stay readable, and out of the TLD the mask keeps.
    private static String maskEmailInText(String match) {
        int at = match.indexOf('@');
        int start = 0;
        while (start < at && isPunctuation(match.charAt(start))) start++;
        int end = match.length();
        while (end > at + 1 && isPunctuation(match.charAt(end - 1))) end--;
        return match.substring(0, start) + PiiMasker.maskEmail(match.substring(start, end)) + match.substring(end);
    }

    private static boolean isPunctuation(char c) {
        return !Character.isLetterOrDigit(c) && !Character.isSurrogate(c);
    }
}
