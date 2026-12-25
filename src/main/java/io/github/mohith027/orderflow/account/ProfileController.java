package io.github.mohith027.orderflow.account;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/me")
@Profile("postgres")
class ProfileController {
    private static final String PRINTABLE = "[^\\p{Cc}]+";
    private final JdbcClient db;

    ProfileController(JdbcClient db) {
        this.db = db;
    }

    record Settings(@NotBlank @Size(max = 80) @Pattern(regexp = PRINTABLE) String displayName,
                    @NotNull Boolean orderUpdates) {}

    @GetMapping("/profile")
    Settings settings(Principal user) {
        return db.sql("SELECT display_name, order_updates FROM accounts WHERE id = ?")
                .param(owner(user)).query(Settings.class).single();
    }

    @PutMapping("/profile")
    Settings update(Principal user, @Valid @RequestBody Settings settings) {
        return db.sql("""
                UPDATE accounts SET display_name = ?, order_updates = ? WHERE id = ?
                RETURNING display_name, order_updates
                """).params(settings.displayName().strip(), settings.orderUpdates(), owner(user))
                .query(Settings.class).single();
    }

    record Destination(
            @NotBlank @Size(max = 80) @Pattern(regexp = PRINTABLE) String recipient,
            @NotBlank @Size(max = 200) @Pattern(regexp = PRINTABLE) String street,
            @NotBlank @Size(max = 80) @Pattern(regexp = PRINTABLE) String city,
            @NotBlank @Size(max = 80) @Pattern(regexp = PRINTABLE) String region,
            @NotNull @Pattern(regexp = "[1-9][0-9]{5}") String pin) {}

    record Address(UUID id, String recipient, String street, String city, String region, String pin) {}

    @GetMapping("/addresses")
    List<Address> addresses(Principal user) {
        return db.sql("""
                SELECT id, recipient, street, city, region, pin FROM addresses
                WHERE account_id = ? ORDER BY id
                """).param(owner(user)).query(Address.class).list();
    }

    @PostMapping("/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    Address create(Principal user, @Valid @RequestBody Destination input) {
        return db.sql("""
                INSERT INTO addresses (id, account_id, recipient, street, city, region, pin)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id, recipient, street, city, region, pin
                """).params(UUID.randomUUID(), owner(user), input.recipient(), input.street(),
                        input.city(), input.region(), input.pin()).query(Address.class).single();
    }

    @GetMapping("/addresses/{id}")
    Address address(Principal user, @PathVariable UUID id) {
        return db.sql("""
                SELECT id, recipient, street, city, region, pin FROM addresses
                WHERE account_id = ? AND id = ?
                """).params(owner(user), id).query(Address.class).optional()
                .orElseThrow(ProfileController::notFound);
    }

    @PutMapping("/addresses/{id}")
    Address replace(Principal user, @PathVariable UUID id, @Valid @RequestBody Destination input) {
        return db.sql("""
                UPDATE addresses SET recipient = ?, street = ?, city = ?, region = ?, pin = ?
                WHERE account_id = ? AND id = ? RETURNING id, recipient, street, city, region, pin
                """).params(input.recipient(), input.street(), input.city(), input.region(), input.pin(),
                        owner(user), id).query(Address.class).optional().orElseThrow(ProfileController::notFound);
    }

    @DeleteMapping("/addresses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(Principal user, @PathVariable UUID id) {
        if (db.sql("DELETE FROM addresses WHERE account_id = ? AND id = ?")
                .params(owner(user), id).update() == 0) {
            throw notFound();
        }
    }

    private static UUID owner(Principal user) {
        return UUID.fromString(user.getName());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Address not found.");
    }
}
