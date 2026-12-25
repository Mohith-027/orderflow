package io.github.mohith027.orderflow.catalogue;

import java.util.UUID;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductImportTests extends PostgresApiSupport {
    private static final String PATH = "/api/v1/admin/products/import";
    private static final String DATA = """
            {"products":[
              {"sku":"AA-DEMO","name":" Stand ","category":"desk","unitPricePaise":2100},
              {"sku":"BB-DEMO","name":"Pad","category":"desk","unitPricePaise":1450}
            ]}
            """;
    private final String email = UUID.randomUUID() + "@example.test";

    @AfterEach
    void clean() {
        jdbc.update("delete from products where sku in ('AA-DEMO','BB-DEMO')");
        jdbc.update("delete from accounts where email = ?", email);
    }

    @Test
    void onlyAdminsCanImportAndFailedJobsLeaveNoPartialProducts() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(DATA))
                .andExpect(status().isUnauthorized());
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        String token = login(email, password);
        upload(token, DATA).andExpect(status().isForbidden());
        jdbc.update("update accounts set role = 'ADMIN' where email = ?", email);
        upload(token, DATA.replace("BB-DEMO", "AA-DEMO")).andExpect(status().isBadRequest());
        upload(token, DATA.replace("1450", "0")).andExpect(status().isBadRequest());
        upload(token, DATA.replace("BB-DEMO", "PEN-01")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/products/AA-DEMO")).andExpect(status().isNotFound());
        upload(token, DATA).andExpect(status().isCreated()).andExpect(jsonPath("$.imported").value(2));
        mvc.perform(get("/api/v1/products/AA-DEMO")).andExpect(jsonPath("$.name").value("Stand"));
        mvc.perform(get("/api/v1/products/BB-DEMO")).andExpect(jsonPath("$.unitPricePaise").value(1450));
        upload(token, DATA.replace("2100", "1250")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/products/AA-DEMO")).andExpect(jsonPath("$.unitPricePaise").value(2100));
    }

    private ResultActions upload(String token, String data) throws Exception {
        return mvc.perform(post(PATH).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(data));
    }
}
