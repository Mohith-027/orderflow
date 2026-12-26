package io.github.mohith027.orderflow.order;

import java.security.Principal;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/v1/me/orders/{id}")
class PaymentController {
    private final Payments payments;

    PaymentController(Payments payments) {
        this.payments = payments;
    }

    record Start(@NotNull Payments.Outcome outcome) {}
    record Complete(@NotNull Payments.Resolution outcome) {}

    @PutMapping("/payment")
    Payments.Result start(Principal user, @PathVariable UUID id, @Valid @RequestBody Start input) {
        return payments.start(OrderController.owner(user), id, input.outcome());
    }

    @PutMapping("/payment/completion")
    Payments.Result complete(Principal user, @PathVariable UUID id, @Valid @RequestBody Complete input) {
        return payments.complete(OrderController.owner(user), id, input.outcome());
    }

    @PutMapping("/cancel")
    Payments.Result cancel(Principal user, @PathVariable UUID id) {
        return payments.cancel(OrderController.owner(user), id);
    }

    @PutMapping("/refund")
    Payments.Result refund(Principal user, @PathVariable UUID id) {
        return payments.refund(OrderController.owner(user), id);
    }
}
