package io.github.mohith027.orderflow;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("metrics")
class MetricsTests {
    @Test
    void recordsQuoteTimingAndPreservesQuoteErrors(@Autowired MockMvc mvc, @Autowired MeterRegistry meters)
            throws Exception {
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"items":[{"sku":"PEN-01","quantity":1}]}
                        """)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"items":[{"sku":"UNKNOWN","quantity":1}]}
                        """)).andExpect(status().is(422));

        assertThat(meters.get("orderflow.operation").tags("operation", "QuoteService.calculate",
                "outcome", "success").timer().count()).isOne();
        assertThat(meters.get("orderflow.operation").tags("operation", "QuoteService.calculate",
                "outcome", "error").timer().count()).isOne();
    }
}
