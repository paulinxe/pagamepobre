package com.pagamepobre.api.functional.group.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class GroupLifetimeControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void new_group_response_includes_ends_at_approximately_30_days_from_now() throws Exception {
        String token = registerAndGetToken();

        Instant before = Instant.now();

        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Viaje a Roma\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.endsAt").isString())
            .andReturn();

        Instant after = Instant.now();

        String endsAtStr = jsonPathValue(result, "endsAt");
        Instant endsAt = Instant.parse(endsAtStr);

        Instant earliest = before.plus(29, ChronoUnit.DAYS);
        Instant latest = after.plus(31, ChronoUnit.DAYS);
        assertThat(endsAt).isBetween(earliest, latest);
    }

    @Test
    void list_includes_ends_at_for_each_group() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Viaje a Roma\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].endsAt").isString());
    }

    // --- Helpers ---

    private String registerAndGetToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        return jsonPathValue(result, "accessToken");
    }

    private static String jsonPathValue(MvcResult result, String field) throws Exception {
        String content = result.getResponse().getContentAsString();
        String prefix = "\"" + field + "\":\"";
        int start = content.indexOf(prefix) + prefix.length();
        int end = content.indexOf("\"", start);
        return content.substring(start, end);
    }
}
