package io.github.mohith027.orderflow.assistant;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Profile("postgres & ai-local")
class LocalAssistant {
    @Bean
    OllamaApi localOllama() {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(8));
        return OllamaApi.builder()
                .baseUrl("http://127.0.0.1:11434")
                .restClientBuilder(RestClient.builder().requestFactory(requests))
                .build();
    }

    @Bean
    ChatModel localChatModel(OllamaApi ollama, @Value("${orderflow.ai.model:qwen2.5:1.5b}") String model) {
        return OllamaChatModel.builder().ollamaApi(ollama)
                .options(OllamaChatOptions.builder().model(model).temperature(0.0).maxTokens(128).build())
                .build();
    }

    @Bean
    @Profile("ai-rag")
    EmbeddingModel policyEmbeddings(OllamaApi ollama,
            @Value("${orderflow.ai.embedding-model:nomic-embed-text}") String model) {
        return OllamaEmbeddingModel.builder().ollamaApi(ollama)
                .options(OllamaEmbeddingOptions.builder().model(model).build()).build();
    }
}
