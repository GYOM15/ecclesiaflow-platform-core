package com.ecclesiaflow.platform.web.observation;

import io.micrometer.common.KeyValue;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;

/**
 * Puts the {@code client} key, one of {@link RequestClients#names()}, on every servlet request observation, hence a
 * {@code client} tag on {@code http.server.requests}: one series then carries each application's flow to the module.
 *
 * <p>An observation stops after Spring Security's chain has cleared its holder, so the token is read from the
 * request attribute where the bearer filter also saves it, which a refusal by the chain's authorization keeps.
 * Every request gets the key, {@link RequestClients#NONE} without a token: Prometheus refuses a meter whose tag
 * keys differ from its siblings'.</p>
 */
public class RequestClientObservationFilter implements ObservationFilter {

    public static final String CLIENT = "client";

    @Override
    public Observation.Context map(Observation.Context context) {
        if (context instanceof ServerRequestObservationContext request) {
            request.addLowCardinalityKeyValue(KeyValue.of(CLIENT, clientOf(request.getCarrier())));
        }
        return context;
    }

    static String clientOf(HttpServletRequest request) {
        Object saved = request.getAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME);
        return saved instanceof SecurityContext security
                ? RequestClients.of(security.getAuthentication())
                : RequestClients.NONE;
    }
}
