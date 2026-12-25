package io.github.mohith027.orderflow.inventory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@Profile("postgres")
@EnableScheduling
@ConditionalOnProperty(name = "orderflow.expiry.enabled", matchIfMissing = true)
class ReservationExpiry {
    private final Reservations reservations;

    ReservationExpiry(Reservations reservations) {
        this.reservations = reservations;
    }

    @Scheduled(fixedDelay = 30000)
    void sweep() {
        // Bound each sweep and commit independently to limit lock duration.
        for (int i = 0; i < 100; i++) {
            if (!reservations.expireOne()) break;
        }
    }
}
