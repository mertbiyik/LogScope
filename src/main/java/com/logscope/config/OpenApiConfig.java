package com.logscope.config;

import com.logscope.security.ApiKeyAuthenticationFilter;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";
    public static final String API_KEY_AUTH_SCHEME = "apiKeyAuth";

    @Bean
    OpenAPI logScopeOpenApi() {
        SecurityScheme bearerScheme = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT");

        SecurityScheme apiKeyScheme = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER)
                .name(ApiKeyAuthenticationFilter.API_KEY_HEADER);

        return new OpenAPI()
                .info(new Info()
                        .title("LogScope API")
                        .version("v1")
                        .description("Self-hosted centralized log collection, search and alerting platform"))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH_SCHEME, bearerScheme)
                        .addSecuritySchemes(API_KEY_AUTH_SCHEME, apiKeyScheme))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH_SCHEME));
    }
}
