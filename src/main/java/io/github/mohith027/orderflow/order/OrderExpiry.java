package io.github.mohith027.orderflow.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
@ConditionalOnProperty(name = "orderflow.expiry.enabled", matchIfMissing = true)
class OrderExpiry {
    private final Payments payments;

    OrderExpiry(Payments payments) {
        this.payments = payments;
    }

    @Scheduled(fixedDelay = 30000)
    void sweep() {
        for (int i = 0; i < 100; i++) {
            if (!payments.expireOne()) break;
        }
    }
}
