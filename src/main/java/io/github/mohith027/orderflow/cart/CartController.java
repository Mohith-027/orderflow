package io.github.mohith027.orderflow.cart;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import io.github.mohith027.orderflow.cart.Carts.Item;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
@RequestMapping("/api/v1/me/cart")
class CartController {
    private final Carts carts;

    CartController(Carts carts) {
        this.carts = carts;
    }

    record Edit(@NotNull @Min(0) Long version,
                @NotNull @Size(max = 20) List<@NotNull @Valid Item> items) {}

    @GetMapping
    Carts.Cart read(Principal user) {
        return carts.read(UUID.fromString(user.getName()));
    }

    @PutMapping
    Carts.Cart replace(Principal user, @Valid @RequestBody Edit input) {
        return carts.replace(UUID.fromString(user.getName()), input.version(), input.items());
    }
}
