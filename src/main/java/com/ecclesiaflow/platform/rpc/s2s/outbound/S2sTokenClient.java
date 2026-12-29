package com.ecclesiaflow.platform.rpc.s2s.outbound;
import com.ecclesiaflow.platform.rpc.s2s.S2sProperties;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

/** Keycloak {@code client_credentials} exchange; every failure surfaces as {@link S2sTokenException}. */
public class S2sTokenClient {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(10);

    private final S2sProperties props;
    private final HttpClient httpClient;
    private final Clock clock;

    public S2sTokenClient(S2sProperties props) {
        this(props, HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build());
    }

    public S2sTokenClient(S2sProperties props, HttpClient httpClient) {
        this(props, httpClient, Clock.systemUTC());
    }

    public S2sTokenClient(S2sProperties props, HttpClient httpClient, Clock clock) {
        this.props = props;
        this.httpClient = httpClient;
        this.clock = clock;
    }

    public S2sToken fetchToken() {
        String body = "grant_type=client_credentials"
                + "&client_id=" + URLEncoder.encode(props.getClientId(), StandardCharsets.UTF_8)
                + "&client_secret=" + URLEncoder.encode(props.getClientSecret(), StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder(URI.create(props.getTokenUrl()))
                .timeout(HTTP_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            // The URL stays out: this message travels into logs and gRPC status causes.
            throw new S2sTokenException("Failed to contact token endpoint", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new S2sTokenException("Interrupted while contacting token endpoint", e);
        }

        if (response.statusCode() != 200) {
            throw new S2sTokenException("Token endpoint rejected credentials: status=" + response.statusCode()
                    + " error=" + extractErrorCode(response.body()));
        }

        JsonNode json;
        try {
            json = JSON.readTree(response.body());
        } catch (JacksonException e) {
            throw new S2sTokenException("Token endpoint returned invalid JSON", e);
        }
        String accessToken = json.path("access_token").asString(null);
        long expiresIn = json.path("expires_in").asLong(0L);
        if (accessToken == null || expiresIn <= 0L) {
            throw new S2sTokenException("Token endpoint response missing access_token or expires_in");
        }

        return new S2sToken(accessToken, clock.instant().plusSeconds(expiresIn));
    }

    private static String extractErrorCode(String body) {
        if (body == null || body.isEmpty()) {
            return "unknown";
        }
        try {
            return JSON.readTree(body).path("error").asString("unknown");
        } catch (JacksonException e) {
            return "unparseable";
        }
    }
}
