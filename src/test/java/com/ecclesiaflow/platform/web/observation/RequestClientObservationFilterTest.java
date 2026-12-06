package com.ecclesiaflow.platform.web.observation;

import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerHttpObservationDocumentation;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

import static org.assertj.core.api.Assertions.assertThat;

class RequestClientObservationFilterTest {

    private final RequestClientObservationFilter filter = new RequestClientObservationFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/members/me");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private void saveToken(String azp) {
        request.setAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME,
                new SecurityContextImpl(RequestClientsTest.token(azp)));
    }

    private String clientOf(Observation.Context context) {
        KeyValue client = context.getLowCardinalityKeyValue(RequestClientObservationFilter.CLIENT);
        return client == null ? null : client.getValue();
    }

    @Test
    @DisplayName("names the client of the token the bearer filter saved on the request")
    void savedToken() {
        saveToken("ecclesiaflow-mobile-android");

        Observation.Context mapped = filter.map(new ServerRequestObservationContext(request, response));

        assertThat(clientOf(mapped)).isEqualTo("android");
    }

    @Test
    @DisplayName("reads other for a token of an unknown client")
    void unknownClient() {
        saveToken("someone-else");

        assertThat(clientOf(filter.map(new ServerRequestObservationContext(request, response)))).isEqualTo("other");
    }

    @Test
    @DisplayName("reads none when no token was authenticated for the request")
    void noToken() {
        assertThat(clientOf(filter.map(new ServerRequestObservationContext(request, response)))).isEqualTo("none");
    }

    @Test
    @DisplayName("reads none when the attribute holds an empty context")
    void emptyContext() {
        request.setAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME,
                new SecurityContextImpl());

        assertThat(clientOf(filter.map(new ServerRequestObservationContext(request, response)))).isEqualTo("none");
    }

    @Test
    @DisplayName("reads none when the attribute holds anything but a security context")
    void foreignAttribute() {
        request.setAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME,
                "ecclesiaflow-frontend");

        assertThat(clientOf(filter.map(new ServerRequestObservationContext(request, response)))).isEqualTo("none");
    }

    @Test
    @DisplayName("ignores the holder, which Spring Security's chain has cleared when an observation stops")
    void ignoresTheHolder() {
        SecurityContextHolder.getContext().setAuthentication(RequestClientsTest.token("ecclesiaflow-frontend"));
        try {
            assertThat(clientOf(filter.map(new ServerRequestObservationContext(request, response))))
                    .isEqualTo("none");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("leaves every other observation untouched")
    void otherObservations() {
        Observation.Context other = new Observation.Context();

        assertThat(filter.map(other)).isSameAs(other);
        assertThat(other.getLowCardinalityKeyValues()).isEmpty();
    }

    @Test
    @DisplayName("the tag reaches the http.server.requests timer, beside Spring's own tags")
    void reachesTheTimer() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        ObservationRegistry observations = ObservationRegistry.create();
        observations.observationConfig()
                .observationHandler(new DefaultMeterObservationHandler(meters))
                .observationFilter(filter);
        saveToken("ecclesiaflow-backoffice");
        response.setStatus(403);

        ServerHttpObservationDocumentation.HTTP_SERVLET_SERVER_REQUESTS
                .observation(null, new DefaultServerRequestObservationConvention(),
                        () -> new ServerRequestObservationContext(request, response), observations)
                .start()
                .stop();

        Timer timer = meters.find("http.server.requests").tag("client", "backoffice").timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
        assertThat(timer.getId().getTag("status")).isEqualTo("403");
        assertThat(timer.getId().getTag("method")).isEqualTo("GET");
    }
}
