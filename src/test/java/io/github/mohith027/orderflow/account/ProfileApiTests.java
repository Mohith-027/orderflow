package io.github.mohith027.orderflow.account;

import com.jayway.jsonpath.JsonPath;
import io.github.mohith027.orderflow.PostgresApiSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class ProfileApiTests extends PostgresApiSupport {
    private static final String PROFILE = "/api/v1/me/profile";
    private static final String ADDRESSES = "/api/v1/me/addresses";
    private static final String ADDRESS = """
            {"recipient":"Demo","street":"1 Example Lane","city":"Test City","region":"Demo","pin":"500001"}
            """;

    @Test
    void profileAndPreferencesBelongToTheSignedInCustomer() throws Exception {
        String owner = customer();
        mvc.perform(put(PROFILE).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\" Demo \",\"orderUpdates\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Demo"));
        mvc.perform(get(PROFILE).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orderUpdates").value(false));
        mvc.perform(get(PROFILE).header("Authorization", customer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orderUpdates").value(true));
        mvc.perform(put(PROFILE).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\" \"}")).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void scopesEveryAddressOperationToItsOwner() throws Exception {
        String owner = customer();
        String other = customer();
        mvc.perform(post(ADDRESSES).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content(ADDRESS.replace("500001", "000000"))).andExpect(status().isBadRequest());
        String body = mvc.perform(post(ADDRESSES).header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON).content(ADDRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String path = ADDRESSES + "/" + JsonPath.<String>read(body, "$.id");
        mvc.perform(get(ADDRESSES).header("Authorization", other)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(path).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(put(path).header("Authorization", other).contentType(MediaType.APPLICATION_JSON)
                .content(ADDRESS)).andExpect(status().isNotFound());
        mvc.perform(delete(path).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get(path).header("Authorization", owner)).andExpect(jsonPath("$.city").value("Test City"));
        mvc.perform(put(path).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content(ADDRESS.replace("Test City", "New City"))).andExpect(status().isOk());
        mvc.perform(get(ADDRESSES).header("Authorization", owner))
                .andExpect(jsonPath("$[0].city").value("New City"));
        mvc.perform(delete(path).header("Authorization", owner)).andExpect(status().isNoContent());
        mvc.perform(get(path).header("Authorization", owner)).andExpect(status().isNotFound());
    }
}
