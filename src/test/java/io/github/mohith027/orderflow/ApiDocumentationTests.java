package io.github.mohith027.orderflow;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles({"postgres", "api-docs"})
class ApiDocumentationTests extends PostgresApiSupport {

    @Test
    void describesPublicAndProtectedOperationsWithoutChangingAccess() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/quotes'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/me/orders'].post.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/admin/orders'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/actuator/health']").doesNotExist());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/orders").header("Authorization", customer()))
                .andExpect(status().isForbidden());
    }
}
