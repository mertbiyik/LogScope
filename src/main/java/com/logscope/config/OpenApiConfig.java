package com.logscope.config;

import com.logscope.dto.ErrorResponse;
import com.logscope.security.ApiKeyAuthenticationFilter;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";
    public static final String API_KEY_AUTH_SCHEME = "apiKeyAuth";
    private static final String ERROR_RESPONSE_SCHEMA = "ErrorResponse";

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

    @Bean
    OpenApiCustomizer errorResponseSchemaCustomizer() {
        return openApi -> {
            ResolvedSchema resolved = ModelConverters.getInstance().readAllAsResolvedSchema(ErrorResponse.class);
            Components components = openApi.getComponents();
            if (components == null) {
                components = new Components();
                openApi.setComponents(components);
            }
            components.addSchemas(ERROR_RESPONSE_SCHEMA, resolved.schema);
            if (resolved.referencedSchemas != null) {
                resolved.referencedSchemas.forEach(components::addSchemas);
            }

            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().values().forEach(pathItem -> pathItem.readOperations().forEach(operation -> {
                if (operation.getResponses() == null) {
                    return;
                }
                operation.getResponses().forEach((statusCode, apiResponse) -> {
                    if (statusCode.startsWith("4") || statusCode.startsWith("5")) {
                        apiResponse.setContent(new Content().addMediaType(
                                "application/json",
                                new MediaType().schema(
                                        new Schema<>().$ref("#/components/schemas/" + ERROR_RESPONSE_SCHEMA))));
                    }
                });
            }));
        };
    }
}
