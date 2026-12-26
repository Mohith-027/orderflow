package io.github.mohith027.orderflow.apidocs;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("api-docs")
class ApiDocumentation {
    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI orderFlowOpenApi() {
        return new OpenAPI()
                .info(new Info().title("OrderFlow API").version("v1")
                        .description("Order management with synthetic payment and delivery."))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }

    @Bean
    OpenApiCustomizer identifyProtectedOperations() {
        return specification -> specification.getPaths().forEach((path, item) -> {
            if (path.equals("/api/v1/me") || path.startsWith("/api/v1/me/")
                    || path.startsWith("/api/v1/admin/")) {
                item.readOperations().forEach(operation ->
                        operation.addSecurityItem(new SecurityRequirement().addList(BEARER)));
            }
        });
    }
}
