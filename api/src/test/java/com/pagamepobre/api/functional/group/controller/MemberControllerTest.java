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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class MemberControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    // --- GET /api/v1/groups/{groupId}/members ---

    @Test
    void approved_member_gets_roster_ordered_by_joined_at() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2))
            .andExpect(jsonPath("$.members[0].id").isString())
            .andExpect(jsonPath("$.members[0].userId").isString())
            .andExpect(jsonPath("$.members[0].displayName").isString())
            .andExpect(jsonPath("$.members[0].joinedAt").isString())
            .andExpect(jsonPath("$.members[1].id").isString())
            .andExpect(jsonPath("$.members[1].userId").isString())
            .andExpect(jsonPath("$.members[1].displayName").isString())
            .andExpect(jsonPath("$.members[1].joinedAt").isString());
    }

    @Test
    void approved_non_creator_gets_same_roster() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members")
                .header("Authorization", "Bearer " + users.tokenC))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2));
    }

    @Test
    void pending_member_get_roster_returns_403() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members")
                .header("Authorization", "Bearer " + users.tokenB))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void non_member_get_roster_returns_403() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members")
                .header("Authorization", "Bearer " + users.tokenD))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void get_roster_without_bearer_returns_401() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void get_roster_nonexistent_group_returns_404() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(get("/api/v1/groups/" + UUID.randomUUID() + "/members")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void roster_does_not_include_pending_members() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2))
            .andExpect(jsonPath("$.members[*].displayName").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("User B display"))))
            .andExpect(jsonPath("$.members[*].displayName").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("User E display"))));
    }

    // --- GET /api/v1/groups/{groupId}/members/pending ---

    @Test
    void creator_gets_pending_members_list() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members/pending")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2))
            .andExpect(jsonPath("$.members[0].id").value(users.memberBId.toString()))
            .andExpect(jsonPath("$.members[0].displayName").value("User B display"))
            .andExpect(jsonPath("$.members[0].requestedAt").isString())
            .andExpect(jsonPath("$.members[1].id").value(users.memberEId.toString()))
            .andExpect(jsonPath("$.members[1].displayName").value("User E display"));
    }

    @Test
    void approved_non_creator_gets_pending_members_list() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members/pending")
                .header("Authorization", "Bearer " + users.tokenC))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2));
    }

    @Test
    void get_pending_after_all_resolved_returns_empty_array() throws Exception {
        TestUsers users = createTestScenario();

        // Approve B and decline E
        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk());

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberEId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members/pending")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(0));
    }

    @Test
    void non_member_get_pending_returns_403() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members/pending")
                .header("Authorization", "Bearer " + users.tokenD))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void get_pending_without_bearer_returns_401() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/members/pending"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void get_pending_nonexistent_group_returns_404() throws Exception {
        String token = registerAndGetToken();

        mockMvc.perform(get("/api/v1/groups/" + UUID.randomUUID() + "/members/pending")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- POST /api/v1/groups/{groupId}/members/{memberId}/approve ---

    @Test
    void creator_approves_pending_member() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("approved"));

        // Verify DB row updated
        String status = jdbcTemplate.queryForObject(
            "SELECT status FROM group_members WHERE id = ?",
            String.class, users.memberBId);
        assertThat(status).isEqualTo("approved");
    }

    @Test
    void approved_non_creator_approves_pending_member() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberEId + "/approve")
                .header("Authorization", "Bearer " + users.tokenC))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("approved"));
    }

    @Test
    void approve_already_approved_member_is_idempotent() throws Exception {
        TestUsers users = createTestScenario();

        // First approve
        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk());

        // Second approve — idempotent
        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("approved"));
    }

    @Test
    void non_member_approve_returns_403() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve")
                .header("Authorization", "Bearer " + users.tokenD))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void approve_without_bearer_returns_401() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId + "/approve"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void approve_nonexistent_member_returns_404() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/members/" + UUID.randomUUID() + "/approve")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- DELETE /api/v1/groups/{groupId}/members/{memberId} ---

    @Test
    void creator_declines_pending_member() throws Exception {
        TestUsers users = createTestScenario();

        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE id = ?",
            Integer.class, users.memberBId);
        assertThat(count).isEqualTo(1);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        // Verify DB row is gone
        count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE id = ?",
            Integer.class, users.memberBId);
        assertThat(count).isEqualTo(0);
    }

    @Test
    void approved_non_creator_declines_pending_member() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberEId)
                .header("Authorization", "Bearer " + users.tokenC))
            .andExpect(status().isNoContent());
    }

    @Test
    void non_member_decline_returns_403() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId)
                .header("Authorization", "Bearer " + users.tokenD))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void decline_already_removed_member_returns_404() throws Exception {
        TestUsers users = createTestScenario();

        // First decline
        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        // Second decline — 404
        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void decline_approved_member_returns_404() throws Exception {
        TestUsers users = createTestScenario();

        // Approve B first
        jdbcTemplate.update(
            "UPDATE group_members SET status = 'approved' WHERE id = ?",
            users.memberBId);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void decline_without_bearer_returns_401() throws Exception {
        TestUsers users = createTestScenario();

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/members/" + users.memberBId))
            .andExpect(status().isUnauthorized());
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

    private TestUsers createTestScenario() throws Exception {
        // User A (creator)
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Group\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String groupId = jsonPathValue(createResult, "id");

        // User B (pending member)
        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenB = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));
        UUID memberBId = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberBId, UUID.fromString(groupId), userIdB, "pending", "User B display", Timestamp.from(Instant.now()));

        // User C (approved non-creator member)
        MvcResult registerResultC = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenC = jsonPathValue(registerResultC, "accessToken");
        UUID userIdC = UUID.fromString(jsonPathValue(registerResultC, "userId"));
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), UUID.fromString(groupId), userIdC, "approved", "User C display", Timestamp.from(Instant.now()));

        // User D (non-member)
        String tokenD = registerAndGetToken();

        // User E (second pending member)
        MvcResult registerResultE = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenE = jsonPathValue(registerResultE, "accessToken");
        UUID userIdE = UUID.fromString(jsonPathValue(registerResultE, "userId"));
        UUID memberEId = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberEId, UUID.fromString(groupId), userIdE, "pending", "User E display", Timestamp.from(Instant.now()));

        return new TestUsers(groupId, tokenA, tokenB, tokenC, tokenD, tokenE, memberBId, memberEId);
    }

    private record TestUsers(
        String groupId,
        String tokenA,
        String tokenB,
        String tokenC,
        String tokenD,
        String tokenE,
        UUID memberBId,
        UUID memberEId
    ) {}
}
