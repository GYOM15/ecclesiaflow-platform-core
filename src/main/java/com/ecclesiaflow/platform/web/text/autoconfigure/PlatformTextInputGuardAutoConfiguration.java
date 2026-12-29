package com.ecclesiaflow.platform.web.text.autoconfigure;

import com.ecclesiaflow.platform.web.text.TextInputGuardModule;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Guards the bodies the API reads, and only them: the guard lives in the MVC converters' own copy of the mapper,
 * so what a module reads from Keycloak, its database or another service, older rows included, is never refused.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({JsonMapper.class, WebMvcConfigurer.class})
@ConditionalOnProperty(prefix = "ecclesiaflow.platform.web.text-input-guard", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class PlatformTextInputGuardAutoConfiguration {

    @Bean
    public WebMvcConfigurer textInputGuardConverters() {
        return new WebMvcConfigurer() {
            @Override
            public void configureMessageConverters(HttpMessageConverters.ServerBuilder converters) {
                // A new converter in the same place: the shared one also serves the HTTP clients built from it.
                // Its exact class: Spring Data's subclass stands first and claims projections only, a plain converter
                // in its place would write every String answer as JSON.
                converters.configureMessageConvertersList(list -> list.replaceAll(converter ->
                        converter.getClass() == JacksonJsonHttpMessageConverter.class
                                ? guarded((JacksonJsonHttpMessageConverter) converter)
                                : converter));
            }
        };
    }

    private static JacksonJsonHttpMessageConverter guarded(JacksonJsonHttpMessageConverter json) {
        JsonMapper mapper = json.getMapper().rebuild().addModule(new TextInputGuardModule()).build();
        JacksonJsonHttpMessageConverter guarded = new JacksonJsonHttpMessageConverter(mapper);
        guarded.setSupportedMediaTypes(json.getSupportedMediaTypes());
        return guarded;
    }
}
