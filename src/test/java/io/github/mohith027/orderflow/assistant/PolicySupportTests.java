package io.github.mohith027.orderflow.assistant;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles({"postgres", "ai-rag"})
@TestPropertySource(properties = "orderflow.expiry.enabled=false")
class PolicySupportTests extends PostgresApiSupport {
    private static final PostgreSQLContainer VECTOR_DB = new PostgreSQLContainer("pgvector/pgvector:pg17");
    private static final String ASK = "/api/v1/me/assistant/support";
    private static final String INDEX = "/api/v1/admin/assistant/policy-index";

    @MockitoBean ChatModel chat;
    @MockitoBean EmbeddingModel embeddings;

    @DynamicPropertySource
    static void vectorDatabase(DynamicPropertyRegistry properties) {
        VECTOR_DB.start();
        properties.add("spring.datasource.url", VECTOR_DB::getJdbcUrl);
        properties.add("spring.datasource.username", VECTOR_DB::getUsername);
        properties.add("spring.datasource.password", VECTOR_DB::getPassword);
    }

    @AfterAll
    static void stopDatabase() {
        VECTOR_DB.close();
    }

    @Test
    void realVectorRetrievalCitesThePassageAndAbstainsWithoutEvidence() throws Exception {
        String customer = customer();
        mvc.perform(post(INDEX).header("Authorization", customer)).andExpect(status().isForbidden());
        verifyNoInteractions(embeddings, chat);

        String operator = operator();
        given(embeddings.embed(anyList())).willAnswer(invocation -> {
            List<String> passages = invocation.getArgument(0);
            return IntStream.range(0, passages.size()).mapToObj(i -> vector(i)).toList();
        });
        mvc.perform(post(INDEX).header("Authorization", operator)).andExpect(status().isOk())
                .andExpect(jsonPath("$.passages").value(4));
        given(embeddings.embed(List.of("How can I return an order?"))).willReturn(List.of(vector(2)));
        given(embeddings.embed(List.of("Can I buy a helicopter?"))).willReturn(List.of(vector(90)));
        given(chat.call(any(SystemMessage.class), any(UserMessage.class))).willAnswer(invocation -> {
            assertThat(invocation.<UserMessage>getArgument(1).getText()).contains("return-eligibility")
                    .doesNotContain("payment-timeouts", "order-tracking", "stock-and-prices");
            return "return-eligibility";
        });

        mvc.perform(post(ASK).header("Authorization", customer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"How can I return an order?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sources[0].id").value("return-eligibility"));
        mvc.perform(post(ASK).header("Authorization", customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"Can I buy a helicopter?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sources").isEmpty());
        given(embeddings.embed(List.of("What is the return policy?")))
                .willThrow(new ResourceAccessException("Synthetic embedding timeout", new SocketTimeoutException()));
        mvc.perform(post(ASK).header("Authorization", customer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is the return policy?\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"sku\":\"BOOK-01\",\"quantity\":1}]}"))
                .andExpect(status().isOk());
    }

    private static float[] vector(int coordinate) {
        float[] result = new float[768];
        result[coordinate] = 1;
        return result;
    }

    private String operator() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        jdbc.update("update accounts set role='ADMIN' where email=?", email);
        return login(email, password);
    }
}
