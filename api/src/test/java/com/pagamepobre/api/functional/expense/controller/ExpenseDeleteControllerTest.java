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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class ExpenseDeleteControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void creator_can_delete_own_expense_returns_204() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expenses WHERE id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(0);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expense_participants WHERE expense_id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(0);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM balance_snapshots WHERE group_id = ?", Integer.class, users.groupId)).isEqualTo(0);
    }

    @Test
    void non_creator_approved_member_can_delete_expense_returns_204() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId)
                .header("Authorization", "Bearer " + users.tokenB))
            .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM expenses WHERE id = ?", Integer.class, UUID.fromString(expenseId))).isEqualTo(0);
    }

    @Test
    void non_member_cannot_delete_returns_403() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);
        String tokenOutsider = registerAndGetToken();

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId)
                .header("Authorization", "Bearer " + tokenOutsider))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"))
            .andExpect(jsonPath("$.message").value("caller_not_group_member"));
    }

    @Test
    void unknown_expense_returns_404() throws Exception {
        TestUsers users = createTwoMemberScenario();

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + UUID.randomUUID())
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("expense_not_found"));
    }

    @Test
    void expense_from_different_group_returns_404() throws Exception {
        TestUsers groupA = createTwoMemberScenario();
        String expenseIdInGroupA = createExpense(groupA.groupId, groupA.tokenA, groupA.memberIdA, groupA.memberIdA, groupA.memberIdB);

        TestUsers groupB = createTwoMemberScenario();

        mockMvc.perform(delete("/api/v1/groups/" + groupB.groupId + "/expenses/" + expenseIdInGroupA)
                .header("Authorization", "Bearer " + groupB.tokenA))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.message").value("expense_not_found"));
    }

    @Test
    void delete_without_bearer_returns_401() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void deleted_expense_not_in_list() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/groups/" + users.groupId + "/expenses")
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isArray())
            .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void balance_snapshots_empty_after_last_expense_deleted() throws Exception {
        TestUsers users = createTwoMemberScenario();
        String expenseId = createExpense(users.groupId, users.tokenA, users.memberIdA, users.memberIdA, users.memberIdB);

        mockMvc.perform(delete("/api/v1/groups/" + users.groupId + "/expenses/" + expenseId)
                .header("Authorization", "Bearer " + users.tokenA))
            .andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM balance_snapshots WHERE group_id = ?", Integer.class, users.groupId)).isEqualTo(0);
    }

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

    private TestUsers createTwoMemberScenario() throws Exception {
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

        UUID memberIdA = jdbcTemplate.queryForObject(
            "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
            UUID.class, groupId, userIdA);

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

        return new TestUsers(groupId, tokenA, tokenB, userIdA, userIdB, memberIdA, memberIdB);
    }

    private String createExpense(UUID groupId, String token, UUID payerId, UUID... participantIds) throws Exception {
        StringBuilder participantsJson = new StringBuilder();
        for (int i = 0; i < participantIds.length; i++) {
            if (i > 0) participantsJson.append(",");
            participantsJson.append("\"").append(participantIds[i]).append("\"");
        }

        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + groupId + "/expenses")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + payerId + "\",\"amountCents\":10000,\"description\":\"Test expense\",\"participantIds\":[" + participantsJson + "]}"))
            .andExpect(status().isCreated())
            .andReturn();
        return jsonPathValue(result, "id");
    }

    private record TestUsers(
        UUID groupId,
        String tokenA,
        String tokenB,
        UUID userIdA,
        UUID userIdB,
        UUID memberIdA,
        UUID memberIdB
    ) {}
}
