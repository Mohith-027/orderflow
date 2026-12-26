package io.github.mohith027.orderflow.catalogue;

import java.util.UUID;

import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class CatalogueApiTests extends PostgresApiSupport {
    @Test
    void publicSearchUsesLiteralTermsInclusiveFiltersAndStablePages() throws Exception {
        mvc.perform(get("/api/v1/categories")).andExpect(status().isOk())
                .andExpect(content().json("[\"drinkware\",\"stationery\"]"));
        mvc.perform(get("/api/v1/products?category=stationery&sort=PRICE_DESC&size=1&page=1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].sku").value("PEN-01"));
        mvc.perform(get("/api/v1/products?q=BOOK&minPaise=12500&maxPaise=12500"))
                .andExpect(jsonPath("$.items[0].name").value("Notebook"));
        mvc.perform(get("/api/v1/products?q=mug-01")).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/v1/products").param("q", "%")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/products/MISSING")).andExpect(status().isNotFound());
    }

    @Test
    void matchesSearchMetacharactersLiterallyInProductNames() throws Exception {
        jdbc.update("insert into products(sku, name, unit_price_paise) values (?, ?, ?)",
                "SEARCH-TEXT", "Demo 100%_!", 100);
        for (String query : new String[] {"%", "_", "!", "100%_!"}) {
            mvc.perform(get("/api/v1/products").param("q", query))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[0].sku").value("SEARCH-TEXT"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=101", "page=-1", "minPaise=5&maxPaise=1", "sort=role", "category=!"})
    void rejectsInvalidQueries(String query) throws Exception {
        mvc.perform(get("/api/v1/products?" + query)).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void onlyCurrentAdminsCanEditAndStaleChangesCannotOverwriteThePrice() throws Exception {
        String path = "/api/v1/admin/products/PEN-01";
        String edit = """
                {"name":"Demo pen","category":"office","unitPricePaise":1650,"version":0}
                """;
        String email = UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        credentials("/accounts", email, password).andExpect(status().isCreated());
        String token = login(email, password);
        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(edit)).andExpect(status().isForbidden());
        jdbc.update("update accounts set role = 'ADMIN' where email = ?", email);
        mvc.perform(put(path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(edit)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(put(path).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(edit.replace("1650", "100"))).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/products/PEN-01")).andExpect(jsonPath("$.category").value("office"));
        mvc.perform(post("/api/v1/quotes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"sku\":\"PEN-01\",\"quantity\":2}]}"))
                .andExpect(jsonPath("$.subtotalPaise").value(3300));
    }
}
