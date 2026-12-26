package io.github.mohith027.orderflow.assistant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles({"postgres", "ai-local", "ai-rag"})
class LocalAssistantProfileTests extends PostgresApiSupport {
    private static final AtomicInteger chatRequests = new AtomicInteger();
    private static HttpServer fakeOllama;

    @Autowired ChatModel chat;
    @Autowired EmbeddingModel embeddings;

    @DynamicPropertySource
    static void configureLoopbackProvider(DynamicPropertyRegistry properties) {
        try {
            fakeOllama = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        fakeOllama.createContext("/api/chat", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                chatRequests.incrementAndGet();
                exchange.sendResponseHeaders(503, -1);
            }
        });
        fakeOllama.start();
        properties.add("orderflow.ai.port", () -> fakeOllama.getAddress().getPort());
    }

    @AfterAll
    static void stopProvider() {
        if (fakeOllama != null) fakeOllama.stop(0);
    }

    @Test
    void realAdaptersUseOneAttemptWhenTheProviderIsUnavailableAndQuotesStillWork() throws Exception {
        assertThat(chat).isInstanceOf(OllamaChatModel.class);
        assertThat(embeddings).isInstanceOf(OllamaEmbeddingModel.class);
        assertThat(chatRequests.get()).isZero();
        mvc.perform(post("/api/v1/me/assistant/recommendations").header("Authorization", customer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"a notebook\"}"))
                .andExpect(status().isServiceUnavailable());
        assertThat(chatRequests.get()).isOne();
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"sku\":\"BOOK-01\",\"quantity\":1}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subtotalPaise").value(12500));
    }
}
