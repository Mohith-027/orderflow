package io.github.mohith027.orderflow.order;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
class FulfilmentController {
    private final Fulfilment fulfilment;

    FulfilmentController(Fulfilment fulfilment) {
        this.fulfilment = fulfilment;
    }

    @GetMapping("/api/v1/admin/orders")
    List<Orders.Summary> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return fulfilment.list(page, size);
    }

    @GetMapping("/api/v1/admin/orders/{id}")
    Orders.Order detail(@PathVariable UUID id) {
        return fulfilment.detail(id);
    }

    @PutMapping("/api/v1/admin/orders/{id}/dispatch")
    Orders.Order dispatch(Principal user, @PathVariable UUID id) {
        return fulfilment.dispatch(OrderController.owner(user), id);
    }

    @PutMapping("/api/v1/admin/orders/{id}/deliver")
    Orders.Order deliver(Principal user, @PathVariable UUID id) {
        return fulfilment.deliver(OrderController.owner(user), id);
    }

    @PutMapping("/api/v1/admin/orders/{id}/receive-return")
    Orders.Order receiveReturn(Principal user, @PathVariable UUID id) {
        return fulfilment.receiveReturn(OrderController.owner(user), id);
    }

    @PutMapping("/api/v1/me/orders/{id}/return")
    Orders.Order requestReturn(Principal user, @PathVariable UUID id) {
        return fulfilment.requestReturn(OrderController.owner(user), id);
    }
}
