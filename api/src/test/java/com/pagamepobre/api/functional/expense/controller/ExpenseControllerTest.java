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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class ExpenseControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    // --- Happy path ---

    @Test
    void post_valid_expense_payer_is_authenticated_user_returns_201() throws Exception {
        TestUsers users = createThreeMemberScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":10000,\"description\":\"Cena viernes\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\",\"" + users.memberIdC + "\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andExpect(jsonPath("$.groupId").value(users.groupId.toString()))
            .andExpect(jsonPath("$.amountCents").value(10000))
            .andExpect(jsonPath("$.description").value("Cena viernes"))
            .andExpect(jsonPath("$.payerId").value(users.memberIdA.toString()))
            .andExpect(jsonPath("$.participantIds").isArray())
            .andExpect(jsonPath("$.participantIds.length()").value(3))
            .andExpect(jsonPath("$.idempotencyKey").value(idempotencyKey))
            .andExpect(jsonPath("$.createdAt").isString())
            .andReturn();

        String expenseId = jsonPathValue(result, "id");

        // Verify expense row
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expenses WHERE id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT amount_cents FROM expenses WHERE id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(10000);
        assertThat(jdbcTemplate.queryForObject("SELECT payer_id FROM expenses WHERE id = ?", UUID.class, UUID.fromString(expenseId))).isEqualTo(users.memberIdA);

        // Verify participant rows
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expense_participants WHERE expense_id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(3);

        // Verify snapshot rows sum to 0
        Integer snapshotSum = jdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(net_balance_cents), 0) FROM balance_snapshots WHERE group_id = ?",
            Integer.class, users.groupId);
        assertThat(snapshotSum).isEqualTo(0);

        // There should be 3 snapshot rows (one per participant)
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM balance_snapshots WHERE group_id = ?", Integer.class, users.groupId)).isEqualTo(3);
    }

    @Test
    void post_valid_expense_payer_is_different_from_authenticated_user_returns_201() throws Exception {
        TestUsers users = createThreeMemberScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdB + "\",\"amountCents\":5000,\"description\":\"Taxi\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.payerId").value(users.memberIdB.toString()))
            .andReturn();

        String expenseId = jsonPathValue(result, "id");
        UUID payerId = jdbcTemplate.queryForObject("SELECT payer_id FROM expenses WHERE id = ?", UUID.class, UUID.fromString(expenseId));
        assertThat(payerId).isEqualTo(users.memberIdB);
    }

    @Test
    void post_expense_payer_not_in_participants_returns_201_with_original_participants() throws Exception {
        TestUsers users = createThreeMemberScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":3000,\"description\":\"Cafe\",\"participantIds\":[\"" + users.memberIdB + "\",\"" + users.memberIdC + "\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.participantIds.length()").value(2))
            .andExpect(jsonPath("$.participantIds[0]").value(users.memberIdB.toString()))
            .andExpect(jsonPath("$.participantIds[1]").value(users.memberIdC.toString()))
            .andExpect(jsonPath("$.payerId").value(users.memberIdA.toString()))
            .andReturn();

        String expenseId = jsonPathValue(result, "id");
        UUID payerId = jdbcTemplate.queryForObject("SELECT payer_id FROM expenses WHERE id = ?", UUID.class, UUID.fromString(expenseId));
        assertThat(payerId).isEqualTo(users.memberIdA);

        Integer snapshotSum = jdbcTemplate.queryForObject(
            "SELECT COALESCE(SUM(net_balance_cents), 0) FROM balance_snapshots WHERE group_id = ?",
            Integer.class, users.groupId);
        assertThat(snapshotSum).isEqualTo(0);
    }

    @Test
    void post_expense_payer_not_in_participants_balance_is_correct() throws Exception {
        TestUsers users = createThreeMemberScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"Payer not in split\",\"participantIds\":[\"" + users.memberIdB + "\",\"" + users.memberIdC + "\"]}"))
            .andExpect(status().isCreated());

        Integer aNet = jdbcTemplate.queryForObject(
            "SELECT net_balance_cents FROM balance_snapshots WHERE group_id = ? AND member_id = ?",
            Integer.class, users.groupId, users.memberIdA);
        Integer bNet = jdbcTemplate.queryForObject(
            "SELECT net_balance_cents FROM balance_snapshots WHERE group_id = ? AND member_id = ?",
            Integer.class, users.groupId, users.memberIdB);
        Integer cNet = jdbcTemplate.queryForObject(
            "SELECT net_balance_cents FROM balance_snapshots WHERE group_id = ? AND member_id = ?",
            Integer.class, users.groupId, users.memberIdC);

        assertThat(aNet).isEqualTo(1000);
        assertThat(bNet).isEqualTo(-500);
        assertThat(cNet).isEqualTo(-500);
    }

    // --- Validation errors ---

    @Test
    void post_with_amount_cents_zero_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":0,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_with_amount_cents_negative_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":-100,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_with_blank_description_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_with_only_one_participant_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_with_non_member_payer_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + UUID.randomUUID() + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_with_non_member_participant_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + UUID.randomUUID() + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // --- Auth ---

    @Test
    void post_without_bearer_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/groups/" + UUID.randomUUID() + "/expenses")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + UUID.randomUUID() + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + UUID.randomUUID() + "\",\"" + UUID.randomUUID() + "\"]}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void post_by_non_member_returns_403() throws Exception {
        TestUsers users = createThreeMemberScenario();
        String tokenD = registerAndGetToken();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + tokenD)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void post_to_nonexistent_group_returns_403() throws Exception {
        String token = registerAndGetToken();
        UUID randomGroupId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/groups/" + randomGroupId + "/expenses")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + UUID.randomUUID() + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + UUID.randomUUID() + "\",\"" + UUID.randomUUID() + "\"]}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // --- Idempotency ---

    @Test
    void post_with_same_idempotency_key_returns_same_expense() throws Exception {
        TestUsers users = createThreeMemberScenario();

        String idempotencyKey = UUID.randomUUID().toString();
        MvcResult result1 = mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":10000,\"description\":\"Cena viernes\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\",\"" + users.memberIdC + "\"]}"))
            .andExpect(status().isCreated())
            .andReturn();

        String expenseId1 = jsonPathValue(result1, "id");

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":10000,\"description\":\"Cena viernes\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\",\"" + users.memberIdC + "\"]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(expenseId1))
            .andExpect(jsonPath("$.createdAt").isString())
            .andReturn();

        // Verify only one expense row exists
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expenses", Integer.class)).isEqualTo(1);
    }

    @Test
    void post_without_idempotency_key_returns_400() throws Exception {
        TestUsers users = createThreeMemberScenario();

        mockMvc.perform(post("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + users.memberIdA + "\",\"amountCents\":1000,\"description\":\"Test\",\"participantIds\":[\"" + users.memberIdA + "\",\"" + users.memberIdB + "\"]}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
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

    private TestUsers createThreeMemberScenario() throws Exception {
        // User A (creator)
        MvcResult registerResultA = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenA = jsonPathValue(registerResultA, "accessToken");
        UUID userIdA = UUID.fromString(jsonPathValue(registerResultA, "userId"));

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Group\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID groupId = UUID.fromString(jsonPathValue(createResult, "id"));

        // Fetch creator's memberId
        UUID memberIdA = jdbcTemplate.queryForObject(
            "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
            UUID.class, groupId, userIdA);

        // User B (approved member)
        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenB = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));
        UUID memberIdB = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberIdB, groupId, userIdB, "approved", "UserB", Timestamp.from(Instant.now()));

        // User C (approved member)
        MvcResult registerResultC = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenC = jsonPathValue(registerResultC, "accessToken");
        UUID userIdC = UUID.fromString(jsonPathValue(registerResultC, "userId"));
        UUID memberIdC = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberIdC, groupId, userIdC, "approved", "UserC", Timestamp.from(Instant.now()));

        return new TestUsers(groupId, tokenA, tokenB, tokenC, userIdA, userIdB, userIdC, memberIdA, memberIdB, memberIdC);
    }

    private record TestUsers(
        UUID groupId,
        String tokenA,
        String tokenB,
        String tokenC,
        UUID userIdA,
        UUID userIdB,
        UUID userIdC,
        UUID memberIdA,
        UUID memberIdB,
        UUID memberIdC
    ) {}
}
