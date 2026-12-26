package io.github.mohith027.orderflow.assistant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres & ai-rag")
class PolicySupportController {
    private final PolicySupport support;

    PolicySupportController(PolicySupport support) {
        this.support = support;
    }

    record Question(@NotBlank @Size(max = 300) String question) {}
    record Indexed(int passages) {}

    @PostMapping("/api/v1/admin/assistant/policy-index")
    Indexed index() {
        return new Indexed(support.reindex());
    }

    @PostMapping("/api/v1/me/assistant/support")
    PolicySupport.Answer ask(@Valid @RequestBody Question input) {
        return support.answer(input.question().strip());
    }
}
