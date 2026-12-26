package io.github.mohith027.orderflow.assistant;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.github.mohith027.orderflow.order.Orders;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@Profile("postgres")
class OrderExplanationController {
    private static final Map<String, String> STATES = Map.of(
            "AWAITING_PAYMENT", "The order is awaiting payment confirmation.",
            "PAID", "Payment is confirmed. Dispatch has not been recorded.",
            "PAYMENT_FAILED", "Payment was rejected and the order did not proceed.",
            "EXPIRED", "The order expired before payment was confirmed.",
            "CANCELLED", "The order was cancelled.",
            "SHIPPED", "The shipment is on its way.",
            "DELIVERED", "Delivery was recorded.",
            "RETURN_REQUESTED", "A return was requested and is awaiting receipt.",
            "REFUNDED", "A refund was recorded.");
    private static final Map<String, String> EVENTS = Map.ofEntries(
            Map.entry("ORDER_PLACED", "The order was placed."),
            Map.entry("PAYMENT_TIMEOUT", "The initial payment response timed out."),
            Map.entry("PAYMENT_CAPTURED", "Payment was confirmed."),
            Map.entry("PAYMENT_REJECTED", "Payment was rejected."),
            Map.entry("PAYMENT_COMPENSATED", "A late payment was reversed."),
            Map.entry("ORDER_EXPIRED", "The reservation expired."),
            Map.entry("ORDER_CANCELLED", "The customer cancelled the order."),
            Map.entry("ORDER_SHIPPED", "The order was dispatched."),
            Map.entry("ORDER_DELIVERED", "The shipment was delivered."),
            Map.entry("RETURN_REQUESTED", "The customer requested a return."),
            Map.entry("RETURN_RECEIVED", "The return was received."),
            Map.entry("ORDER_REFUNDED", "The payment was refunded."));
    private final Orders orders;
    private final AssistantModel model;
    private final ObjectMapper json;

    OrderExplanationController(Orders orders, AssistantModel model, ObjectMapper json) {
        this.orders = orders;
        this.model = model;
        this.json = json;
    }

    record Explanation(String summary, String highlight, Orders.Event evidence) {}

    @PostMapping("/api/v1/me/orders/{id}/explanation")
    Explanation explain(Principal user, @PathVariable UUID id) {
        var order = orders.detail(UUID.fromString(user.getName()), id);
        String summary = STATES.getOrDefault(order.state(), "See the order activity for the recorded status.");
        List<Orders.Event> events = order.events().reversed().stream()
                .filter(event -> EVENTS.containsKey(event.eventType())).limit(12).toList();
        if (events.isEmpty()) return new Explanation(summary, null, null);

        String reply = model.ask("""
                Select the recorded event that best helps explain the CURRENT status.
                Reply with only its 1-based position in the newest-first events array.
                If no event explains the current status, reply NONE. Do not predict an ETA or infer a cause.
                """, json.writeValueAsString(Map.of("state", order.state(), "events", events)));
        if (reply == null || !reply.strip().matches("[1-9][0-9]?")) return new Explanation(summary, null, null);
        int index = Integer.parseInt(reply.strip()) - 1;
        if (index >= events.size()) return new Explanation(summary, null, null);
        var evidence = events.get(index);
        return new Explanation(summary, EVENTS.get(evidence.eventType()), evidence);
    }
}
