package io.github.mohith027.orderflow.quote;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class QuoteApiTests {

    @Autowired
    MockMvc mvc;

    @Test
    void calculatesAnInrQuoteFromCataloguePrices() throws Exception {
        submit("""
                {"items":[{"sku":"MUG-01","quantity":2},{"sku":"PEN-01","quantity":3}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.items[0].unitPricePaise").value(24950))
                .andExpect(jsonPath("$.items[0].lineTotalPaise").value(49900))
                .andExpect(jsonPath("$.items[1].lineTotalPaise").value(4725))
                .andExpect(jsonPath("$.subtotalPaise").value(54625));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"items\":[]}",
            "{\"items\":[null]}",
            "{\"items\":[{\"sku\":\" \",\"quantity\":1}]}",
            "{\"items\":[{\"sku\":\"MUG-01\",\"quantity\":0}]}",
            "{\"items\":[{\"sku\":\"MUG-01\",\"quantity\":100}]}",
            "{\"items\":[{\"sku\":\"MUG-01\",\"quantity\":1.9}]}",
            "{\"items\":[{\"sku\":\"MUG-01\",\"quantity\":1,\"unitPricePaise\":1}]}"
    })
    void rejectsInvalidInputsAndPriceOverrides(String body) throws Exception {
        submit(body).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void rejectsRepeatedSkusEvenWhenQuantitiesAreIndividuallyValid() throws Exception {
        submit("""
                {"items":[{"sku":"MUG-01","quantity":99},{"sku":"MUG-01","quantity":1}]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("Duplicate SKU MUG-01. Use one line per SKU."));
    }

    @Test
    void returnsAProblemForAnUnknownSku() throws Exception {
        submit("""
                {"items":[{"sku":"UNKNOWN","quantity":1}]}
                """)
                .andExpect(status().is(422))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Unknown SKU UNKNOWN."));
    }

    private ResultActions submit(String body) throws Exception {
        return mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
