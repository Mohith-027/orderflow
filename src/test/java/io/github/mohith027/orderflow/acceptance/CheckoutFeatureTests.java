package io.github.mohith027.orderflow.acceptance;

import io.cucumber.core.cli.Main;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("postgres")
class CheckoutFeatureTests {

    @Test
    void paymentRecoveryScenarios() {
        byte result = Main.run(new String[]{
            "--glue", CheckoutSteps.class.getPackageName(),
            "--plugin", "pretty",
            "classpath:features/payment-recovery.feature"
        }, getClass().getClassLoader());

        assertThat(result).as("Cucumber exit status").isZero();
    }
}
