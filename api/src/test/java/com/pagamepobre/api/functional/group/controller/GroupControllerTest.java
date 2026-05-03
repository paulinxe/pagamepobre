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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Full Spring context against the dev DB. No @Transactional — needs committed rows for DB assertions.
// Each test truncates all tables for a clean slate.
@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class GroupControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        jdbcTemplate.execute("TRUNCATE TABLE group_members, refresh_tokens, groups, users");
    }

    // --- Happy path ---

    @Test
    void post_valid_group_returns_201_with_id_name_and_created_at() throws Exception {
        String token = registerAndGetToken();

        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Viaje a Roma\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andExpect(jsonPath("$.name").value("Viaje a Roma"))
            .andExpect(jsonPath("$.createdAt").isString())
            .andReturn();

        String groupId = jsonPathValue(result, "id");
        assertThatCode(() -> UUID.fromString(groupId))
            .as("id must be a valid UUID").doesNotThrowAnyException();
    }

    @Test
    void post_valid_group_persists_groups_and_group_members_rows() throws Exception {
        String token = registerAndGetToken();

        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Vacaciones\",\"displayName\":\"Admin\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(result, "id");

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM groups", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM groups WHERE id = ?", Integer.class, UUID.fromString(groupId))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE group_id = ? AND status = 'approved'",
            Integer.class, UUID.fromString(groupId))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT display_name FROM group_members WHERE group_id = ?",
            String.class, UUID.fromString(groupId))).isEqualTo("Admin");
    }

    // --- Validation errors ---

    @Test
    void post_blank_name_returns_400_validation_error() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_one_char_name_returns_400_validation_error() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_51_char_name_returns_400_validation_error() throws Exception {
        String token = registerAndGetToken();
        String name51 = "a".repeat(51);

        mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name51 + "\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // --- Auth ---

    @Test
    void post_without_bearer_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo\",\"displayName\":\"Paulo\"}"))
            .andExpect(status().isUnauthorized());
    }

    // --- GET /groups/:id ---

    @Test
    void get_group_as_creator_returns_200_with_group_data() throws Exception {
        String token = registerAndGetToken();

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        mockMvc.perform(get("/api/v1/groups/" + groupId)
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(groupId))
            .andExpect(jsonPath("$.name").value("Mi Grupo"))
            .andExpect(jsonPath("$.createdAt").isString());
    }

    @Test
    void get_group_as_non_member_returns_403() throws Exception {
        // User A creates a group
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Secreto\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        // User B tries to access it
        String tokenB = registerAndGetToken();
        mockMvc.perform(get("/api/v1/groups/" + groupId)
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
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
