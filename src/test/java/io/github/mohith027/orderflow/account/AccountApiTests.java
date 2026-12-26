package io.github.mohith027.orderflow.account;

import java.util.UUID;

import com.nimbusds.jwt.SignedJWT;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class AccountApiTests extends PostgresApiSupport {
    @Test
    void normalizesUniqueEmailsAndNeverReturnsCredentials() throws Exception {
        String password = UUID.randomUUID().toString();
        credentials("/accounts", "Demo@example.test", password)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("demo@example.test"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString(password))));
        credentials("/accounts", "demo@example.test", password).andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        credentials("/accounts", "other@example.test", password).andExpect(status().isCreated());
        assertThat(jdbc.queryForList("select password_hash from accounts where email in (?, ?)",
                String.class, "demo@example.test", "other@example.test"))
                .hasSize(2).doesNotHaveDuplicates().doesNotContain(password);
        String token = login("DEMO@example.test", password);
        mvc.perform(get("/api/v1/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("demo@example.test"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        jdbc.update("delete from accounts where email = ?", "demo@example.test");
        mvc.perform(get("/api/v1/me").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void publishesOnlyThePublicKeyForGatewayVerification() throws Exception {
        String token = customer().substring("Bearer ".length());
        String keyId = SignedJWT.parse(token).getHeader().getKeyID();

        mvc.perform(get("/internal/jwks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].kid").value(keyId))
                .andExpect(jsonPath("$.keys[0].n").isString())
                .andExpect(jsonPath("$.keys[0].e").isString())
                .andExpect(jsonPath("$.keys[0].d").doesNotExist())
                .andExpect(jsonPath("$.keys[0].p").doesNotExist())
                .andExpect(jsonPath("$.keys[0].q").doesNotExist());
    }

    @Test
    void rejectsInvalidRegistrationAndRoleInjection() throws Exception {
        credentials("/accounts", "bad-email", UUID.randomUUID().toString()).andExpect(status().isBadRequest());
        credentials("/accounts", "test@example.test", "short").andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("short"))));
        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"test@example.test","password":"%s","role":"ADMIN"}
                """.formatted(UUID.randomUUID()))).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBadPasswordsAndMissingOrInvalidBearerTokens() throws Exception {
        String wrong = UUID.randomUUID().toString();
        credentials("/accounts", "test@example.test", UUID.randomUUID().toString()).andExpect(status().isCreated());
        credentials("/auth/login", "test@example.test", wrong).andExpect(status().isUnauthorized());
        credentials("/auth/login", "unknown@example.test", wrong).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer broken"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/products").header("Authorization", customer()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
    }
}
