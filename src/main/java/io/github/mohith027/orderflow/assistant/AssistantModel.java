package io.github.mohith027.orderflow.assistant;

import java.util.concurrent.Semaphore;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("postgres")
class AssistantModel {
    private final ObjectProvider<ChatModel> model;
    private final Semaphore capacity = new Semaphore(2);

    AssistantModel(ObjectProvider<ChatModel> model) {
        this.model = model;
    }

    String ask(String rules, String data) {
        var provider = model.getIfAvailable();
        if (provider == null || !capacity.tryAcquire()) {
            throw unavailable();
        }
        try {
            return provider.call(new SystemMessage(rules), new UserMessage(data));
        } catch (RuntimeException unavailable) {
            // Provider responses may include request text. Keep them out of errors and logs.
            throw unavailable();
        } finally {
            capacity.release();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "The assistant is temporarily unavailable.");
    }
}
