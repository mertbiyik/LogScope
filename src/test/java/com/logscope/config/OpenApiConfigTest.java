package com.logscope.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.Test;

class OpenApiConfigTest {

    @Test
    void errorResponseSchemaCustomizerAssignsErrorResponseRefToClientAndServerErrorsOnly() {
        MediaType successMediaType = new MediaType().schema(new Schema<>().$ref("#/components/schemas/LogAcceptedResponse"));
        ApiResponse accepted = new ApiResponse()
                .description("Accepted")
                .content(new Content().addMediaType("application/json", successMediaType));
        ApiResponse badRequest = new ApiResponse().description("Bad Request");
        ApiResponse unauthorized = new ApiResponse().description("Unauthorized");
        ApiResponse tooManyRequests = new ApiResponse().description("Too Many Requests");

        Operation postOp = new Operation().responses(new ApiResponses()
                .addApiResponse("202", accepted)
                .addApiResponse("400", badRequest)
                .addApiResponse("401", unauthorized)
                .addApiResponse("429", tooManyRequests));

        OpenAPI openApi = new OpenAPI().paths(new Paths().addPathItem("/api/v1/logs", new PathItem().post(postOp)));

        new OpenApiConfig().errorResponseSchemaCustomizer().customise(openApi);

        assertThat(openApi.getComponents().getSchemas()).containsKey("ErrorResponse");
        assertThat(accepted.getContent().get("application/json").getSchema().get$ref())
                .isEqualTo("#/components/schemas/LogAcceptedResponse");
        for (ApiResponse errorResponse : new ApiResponse[] {badRequest, unauthorized, tooManyRequests}) {
            assertThat(errorResponse.getContent()).containsKey("application/json");
            assertThat(errorResponse.getContent().get("application/json").getSchema().get$ref())
                    .isEqualTo("#/components/schemas/ErrorResponse");
        }
    }
}
