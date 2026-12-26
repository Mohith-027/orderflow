package io.github.mohith027.orderflow.assistant;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
class ShoppingAssistantController {
    private final ShoppingRecommendations shopping;

    ShoppingAssistantController(ShoppingRecommendations shopping) {
        this.shopping = shopping;
    }

    record Question(@NotBlank @Size(max = 300) String question) {}
    record Recommendations(List<ShoppingRecommendations.Pick> products) {}

    @PostMapping("/api/v1/me/assistant/recommendations")
    Recommendations recommend(@Valid @RequestBody Question request) {
        return new Recommendations(shopping.recommend(request.question().strip()));
    }
}
