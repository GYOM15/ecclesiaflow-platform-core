package com.ecclesiaflow.platform.web.observation.autoconfigure;

import com.ecclesiaflow.platform.web.observation.RequestClientObservationFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What every servlet module's {@code http.server.requests} says beyond Spring Boot's tags, without code in the module:
 * the calling application. {@code ecclesiaflow.platform.web.observation.client-tag.enabled=false} removes the tag.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class PlatformHttpObservationAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "io.micrometer.observation.ObservationFilter",
            "org.springframework.http.server.observation.ServerRequestObservationContext",
            "org.springframework.security.web.context.RequestAttributeSecurityContextRepository",
            "org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken"})
    @ConditionalOnProperty(prefix = "ecclesiaflow.platform.web.observation.client-tag", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    static class ClientTagConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public RequestClientObservationFilter requestClientObservationFilter() {
            return new RequestClientObservationFilter();
        }
    }
}
