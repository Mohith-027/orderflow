package io.github.mohith027.orderflow.order;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@RequestMapping("/api/v1/me/orders")
class OrderController {
    private final Orders orders;

    OrderController(Orders orders) {
        this.orders = orders;
    }

    record Placement(@NotNull UUID idempotencyKey, @NotNull @Min(1) Long cartVersion, @NotNull UUID addressId) {}

    @PostMapping
    Orders.Order place(Principal user, @Valid @RequestBody Placement input) {
        return orders.place(owner(user), input.idempotencyKey(), input.cartVersion(), input.addressId());
    }

    @GetMapping
    List<Orders.Summary> history(Principal user,
                                 @RequestParam(defaultValue = "0") @Min(0) int page,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return orders.history(owner(user), page, size);
    }

    @GetMapping("/{id}")
    Orders.Order detail(Principal user, @PathVariable UUID id) {
        return orders.detail(owner(user), id);
    }

    static UUID owner(Principal user) {
        return UUID.fromString(user.getName());
    }
}
