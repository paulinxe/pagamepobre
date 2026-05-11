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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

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
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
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
            .andExpect(jsonPath("$.endsAt").isString())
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
        assertThat(jdbcTemplate.queryForObject(
            "SELECT ends_at FROM groups WHERE id = ?", Timestamp.class, UUID.fromString(groupId)))
            .isNotNull();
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

    // --- GET /api/v1/groups ---

    @Test
    void get_groups_with_no_memberships_returns_200_empty_array() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void get_groups_with_one_approved_membership_returns_200_with_group() throws Exception {
        String token = registerAndGetToken();

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(groupId))
            .andExpect(jsonPath("$[0].name").value("Mi Grupo"))
            .andExpect(jsonPath("$[0].createdAt").isString());
    }

    @Test
    void get_groups_with_multiple_memberships_returns_200_sorted_by_created_at_desc() throws Exception {
        String token = registerAndGetToken();

        MvcResult result1 = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Primero\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        // Small sleep to ensure distinct created_at timestamps
        Thread.sleep(10);

        MvcResult result2 = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Segundo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId1 = jsonPathValue(result1, "id");
        String groupId2 = jsonPathValue(result2, "id");

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].id").value(groupId2))
            .andExpect(jsonPath("$[0].name").value("Grupo Segundo"))
            .andExpect(jsonPath("$[1].id").value(groupId1))
            .andExpect(jsonPath("$[1].name").value("Grupo Primero"));
    }

    @Test
    void get_groups_with_only_pending_membership_returns_200_empty_array() throws Exception {
        // User A creates a group
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Privado\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        // User B registers and gets both token and userId
        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenB = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));

        // Insert a pending membership for User B directly (no invite API yet)
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), UUID.fromString(groupId), userIdB, "pending", "PendingUser", Timestamp.from(Instant.now()));

        // User B lists groups — should see empty array
        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray())
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void get_groups_without_bearer_returns_401() throws Exception {
        mockMvc.perform(get("/api/v1/groups"))
            .andExpect(status().isUnauthorized());
    }

    // --- POST /api/v1/groups/:id/invites ---

    @Test
    void post_invite_as_approved_member_returns_200_with_token() throws Exception {
        String token = registerAndGetToken();

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        MvcResult inviteResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isString())
            .andReturn();

        String tokenValue = jsonPathValue(inviteResult, "token");
        assertThat(tokenValue.length()).isGreaterThanOrEqualTo(22);

        // Verify row exists in invite_tokens
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM invite_tokens WHERE group_id = ?",
            Integer.class, UUID.fromString(groupId))).isEqualTo(1);
    }

    @Test
    void post_invite_is_idempotent_returns_same_token() throws Exception {
        String token = registerAndGetToken();

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        MvcResult inviteResult1 = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();

        String token1 = jsonPathValue(inviteResult1, "token");

        MvcResult inviteResult2 = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();

        String token2 = jsonPathValue(inviteResult2, "token");

        assertThat(token1).isEqualTo(token2);
    }

    @Test
    void post_invite_by_second_approved_member_returns_same_token() throws Exception {
        // User A creates a group
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Compartido\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        // User A gets the invite token
        MvcResult inviteResultA = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andReturn();

        String tokenFromA = jsonPathValue(inviteResultA, "token");

        // User B registers and is added as approved member directly
        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenB = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));

        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), UUID.fromString(groupId), userIdB, "approved", "UserB", Timestamp.from(Instant.now()));

        // User B requests invite token
        MvcResult inviteResultB = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isOk())
            .andReturn();

        String tokenFromB = jsonPathValue(inviteResultB, "token");

        assertThat(tokenFromB).isEqualTo(tokenFromA);
    }

    @Test
    void post_invite_as_non_member_returns_403() throws Exception {
        // User A creates a group
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Grupo Secreto\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        // User B tries to get invite
        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void post_invite_without_bearer_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/groups/" + UUID.randomUUID() + "/invites"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void post_invite_token_is_url_safe() throws Exception {
        String token = registerAndGetToken();

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String groupId = jsonPathValue(createResult, "id");

        MvcResult inviteResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();

        String tokenValue = jsonPathValue(inviteResult, "token");
        assertThat(tokenValue).matches("^[A-Za-z0-9_-]+$");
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
