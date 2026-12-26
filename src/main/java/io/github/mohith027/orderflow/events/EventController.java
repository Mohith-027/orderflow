package io.github.mohith027.orderflow.events;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
class EventController {
    private final Outbox outbox;
    private final Notifications notifications;

    EventController(Outbox outbox, Notifications notifications) {
        this.outbox = outbox;
        this.notifications = notifications;
    }

    @GetMapping("/api/v1/me/notifications")
    List<Notifications.Notice> notifications(Principal user, @RequestParam(defaultValue = "0") @Min(0) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return notifications.list(UUID.fromString(user.getName()), page, size);
    }

    @GetMapping("/api/v1/admin/outbox/dead")
    List<Outbox.Status> dead(@RequestParam(defaultValue = "0") @Min(0) int page,
                             @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return outbox.failed(page, size);
    }

    @PutMapping("/api/v1/admin/outbox/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void retry(@PathVariable @Min(1) long id) {
        outbox.retry(id);
    }
}
