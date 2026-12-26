package io.github.mohith027.orderflow.assistant;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles({"postgres", "ai-local", "ai-rag"})
class LocalAssistantProfileTests extends PostgresApiSupport {
    @Autowired ChatModel chat;
    @Autowired EmbeddingModel embeddings;

    @Test
    void realAdaptersCanStartWithoutAProviderAndKeepQuotesAvailable() throws Exception {
        assertThat(chat).isInstanceOf(OllamaChatModel.class);
        assertThat(embeddings).isInstanceOf(OllamaEmbeddingModel.class);
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"sku\":\"BOOK-01\",\"quantity\":1}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subtotalPaise").value(12500));
    }
}
