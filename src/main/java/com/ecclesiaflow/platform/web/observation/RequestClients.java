package com.ecclesiaflow.platform.web.observation;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The application behind a request, named from a closed list by its access token's {@code azp}: a metric tag never
 * carries a value the caller chose, and Prometheus holds a bounded number of series whatever the tokens say.
 */
public final class RequestClients {

    /** No authenticated access token: a public route, a missing token or one the module refused to read. */
    public static final String NONE = "none";

    /** A token issued to a client the list does not name, or carrying no {@code azp}. */
    public static final String OTHER = "other";

    static final String AZP = "azp";

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("ecclesiaflow-frontend", "web"),
            Map.entry("ecclesiaflow-mobile-ios", "ios"),
            Map.entry("ecclesiaflow-mobile-android", "android"),
            Map.entry("ecclesiaflow-backoffice", "backoffice"),
            Map.entry("ecclesiaflow-moderation-cli", "moderation-cli"),
            Map.entry("ecclesiaflow-billing-cli", "billing-cli"),
            Map.entry("ecclesiaflow-auth-backend", "auth"),
            Map.entry("ecclesiaflow-members-backend", "members"),
            Map.entry("ecclesiaflow-church-backend", "church"),
            Map.entry("ecclesiaflow-communication-backend", "communication"),
            Map.entry("ecclesiaflow-chat-backend", "chat"),
            Map.entry("ecclesiaflow-billing-backend", "billing"));

    private RequestClients() {
    }

    /** The short name of the client an authenticated access token was issued to, {@link #NONE} without one. */
    public static String of(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token) || !token.isAuthenticated()) {
            return NONE;
        }
        return ofAzp(token.getToken().getClaimAsString(AZP));
    }

    /** The short name of a client id, {@link #OTHER} for one the list does not name. */
    public static String ofAzp(String azp) {
        return azp == null ? OTHER : NAMES.getOrDefault(azp, OTHER);
    }

    /** Every value the tag can take. */
    public static Set<String> names() {
        Set<String> names = new TreeSet<>(NAMES.values());
        names.add(NONE);
        names.add(OTHER);
        return Set.copyOf(names);
    }
}
