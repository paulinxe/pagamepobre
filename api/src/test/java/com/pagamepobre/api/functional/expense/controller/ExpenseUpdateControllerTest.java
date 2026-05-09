package com.pagamepobre.api.functional.expense.controller;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class ExpenseUpdateControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void creator_can_update_own_expense_returns_200() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":5000,\"description\":\"Updated cena\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(s.expenseId.toString()))
            .andExpect(jsonPath("$.groupId").value(s.groupId.toString()))
            .andExpect(jsonPath("$.amountCents").value(5000))
            .andExpect(jsonPath("$.description").value("Updated cena"))
            .andExpect(jsonPath("$.payerId").value(s.userIdA.toString()))
            .andExpect(jsonPath("$.participantIds.length()").value(2))
            .andExpect(jsonPath("$.createdAt").isString())
            .andExpect(jsonPath("$.updatedAt").isString());

        Timestamp updatedAt = jdbcTemplate.queryForObject(
            "SELECT updated_at FROM expenses WHERE id = ?", Timestamp.class, s.expenseId);
        assertThat(updatedAt).isNotNull();

        Integer snapshotSum = jdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(net_balance_cents), 0) FROM balance_snapshots WHERE group_id = ?",
            Integer.class, s.groupId);
        assertThat(snapshotSum).isEqualTo(0);
    }

    @Test
    void non_creator_approved_member_can_update_expense_returns_200() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdB + "\",\"amountCents\":3000,\"description\":\"B updates\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\",\"" + s.userIdC + "\"]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(s.expenseId.toString()))
            .andExpect(jsonPath("$.payerId").value(s.userIdB.toString()))
            .andExpect(jsonPath("$.updatedAt").isString());
    }

    @Test
    void updated_at_is_null_on_newly_created_expense() throws Exception {
        Scenario s = setupScenario();

        String content = mockMvc.perform(get("/api/v1/groups/" + s.groupId + "/expenses")
                .header("Authorization", "Bearer " + s.tokenA))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(content).contains("\"updatedAt\":null");
    }

    @Test
    void updated_at_is_set_after_update() throws Exception {
        Scenario s = setupScenario();

        String beforeContent = mockMvc.perform(get("/api/v1/groups/" + s.groupId + "/expenses")
                .header("Authorization", "Bearer " + s.tokenA))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(beforeContent).contains("\"updatedAt\":null");

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":6000,\"description\":\"Updated\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isOk());

        String afterContent = mockMvc.perform(get("/api/v1/groups/" + s.groupId + "/expenses")
                .header("Authorization", "Bearer " + s.tokenA))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(afterContent).doesNotContain("\"updatedAt\":null");
        assertThat(afterContent).contains("\"updatedAt\":");
    }

    @Test
    void non_member_cannot_edit_returns_403() throws Exception {
        Scenario s = setupScenario();
        String tokenD = registerAndGetToken();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + tokenD)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"))
            .andExpect(jsonPath("$.message").value("caller_not_group_member"));
    }

    @Test
    void unknown_expense_returns_404() throws Exception {
        Scenario s = setupScenario();
        UUID unknownExpenseId = UUID.randomUUID();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + unknownExpenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("expense_not_found"));
    }

    @Test
    void expense_from_different_group_returns_404() throws Exception {
        Scenario s = setupScenario();

        String tokenB = registerAndGetToken(); // different user
        UUID otherGroupId = createGroup(tokenB);

        mockMvc.perform(put("/api/v1/groups/" + otherGroupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("expense_not_found"));
    }

    @Test
    void invalid_amount_cents_returns_400() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":0,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void invalid_payer_not_member_returns_400() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + UUID.randomUUID() + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.message").value("payer_not_group_member"));
    }

    @Test
    void invalid_participant_not_member_returns_400() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .header("Authorization", "Bearer " + s.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + UUID.randomUUID() + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.message").value("all_participants_must_be_approved_members"));
    }

    @Test
    void put_without_bearer_returns_401() throws Exception {
        Scenario s = setupScenario();

        mockMvc.perform(put("/api/v1/groups/" + s.groupId + "/expenses/" + s.expenseId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void create_expense_response_includes_null_updated_at() throws Exception {
        Scenario s = setupScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/groups/" + s.groupId + "/expenses")
                .header("Authorization", "Bearer " + s.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + s.userIdA + "\",\"amountCents\":5000,\"description\":\"Test create with updatedAt\",\"participantIds\":[\"" + s.userIdA + "\",\"" + s.userIdB + "\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.updatedAt").doesNotExist());
    }

    // --- Helpers ---

    private String registerAndGetToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String content = result.getResponse().getContentAsString();
        return extractJsonStringValue(content, "accessToken");
    }

    private UUID createGroup(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Other Group\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        return UUID.fromString(extractJsonStringValue(result.getResponse().getContentAsString(), "id"));
    }

    private Scenario setupScenario() throws Exception {
        MvcResult registerResultA = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String contentA = registerResultA.getResponse().getContentAsString();
        String tokenA = extractJsonStringValue(contentA, "accessToken");
        UUID userIdA = UUID.fromString(extractJsonStringValue(contentA, "userId"));

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Group\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID groupId = UUID.fromString(extractJsonStringValue(createResult.getResponse().getContentAsString(), "id"));

        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String contentB = registerResultB.getResponse().getContentAsString();
        String tokenB = extractJsonStringValue(contentB, "accessToken");
        UUID userIdB = UUID.fromString(extractJsonStringValue(contentB, "userId"));
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), groupId, userIdB, "approved", "UserB", Timestamp.from(Instant.now()));

        MvcResult registerResultC = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String contentC = registerResultC.getResponse().getContentAsString();
        String tokenC = extractJsonStringValue(contentC, "accessToken");
        UUID userIdC = UUID.fromString(extractJsonStringValue(contentC, "userId"));
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            UUID.randomUUID(), groupId, userIdC, "approved", "UserC", Timestamp.from(Instant.now()));

        String idempotencyKey = UUID.randomUUID().toString();
        MvcResult createExpenseResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/expenses")
                .header("Authorization", "Bearer " + tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + userIdA + "\",\"amountCents\":10000,\"description\":\"Cena viernes\",\"participantIds\":[\"" + userIdA + "\",\"" + userIdB + "\",\"" + userIdC + "\"]}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID expenseId = UUID.fromString(extractJsonStringValue(createExpenseResult.getResponse().getContentAsString(), "id"));

        return new Scenario(groupId, expenseId, tokenA, tokenB, tokenC, userIdA, userIdB, userIdC);
    }

    private static String extractJsonStringValue(String content, String field) {
        String prefix = "\"" + field + "\":\"";
        int start = content.indexOf(prefix) + prefix.length();
        int end = content.indexOf("\"", start);
        return content.substring(start, end);
    }

    private record Scenario(
        UUID groupId,
        UUID expenseId,
        String tokenA,
        String tokenB,
        String tokenC,
        UUID userIdA,
        UUID userIdB,
        UUID userIdC
    ) {}
}
