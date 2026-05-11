package com.pagamepobre.api.functional.expense.controller;

import com.jayway.jsonpath.JsonPath;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class BalanceControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void returns_200_with_empty_entries_when_group_has_no_expenses() throws Exception {
        TestSetup setup = createTwoMemberScenario();

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/balances")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.entries").isArray())
            .andExpect(jsonPath("$.entries.length()").value(0));
    }

    @Test
    void returns_balances_sorted_by_net_desc() throws Exception {
        TestSetup setup = createTwoMemberScenario();

        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 1000, "Lunch", List.of(setup.memberIdA, setup.memberIdB));

        MvcResult result = mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/balances")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.entries.length()").value(2))
            .andReturn();

        String content = result.getResponse().getContentAsString();

        assertThat((int) JsonPath.read(content, "$.entries[0].netBalanceCents")).isEqualTo(500);
        assertThat((int) JsonPath.read(content, "$.entries[1].netBalanceCents")).isEqualTo(-500);

        assertThat((String) JsonPath.read(content, "$.entries[0].displayName")).isEqualTo(setup.displayNameA);
        assertThat((String) JsonPath.read(content, "$.entries[1].displayName")).isEqualTo(setup.displayNameB);

        assertThat((String) JsonPath.read(content, "$.entries[0].memberId")).isEqualTo(setup.memberIdA.toString());
        assertThat((String) JsonPath.read(content, "$.entries[1].memberId")).isEqualTo(setup.memberIdB.toString());
    }

    @Test
    void returns_403_when_caller_is_not_a_member() throws Exception {
        TestSetup setup = createTwoMemberScenario();
        String tokenC = registerAndGetToken();

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/balances")
                .header("Authorization", "Bearer " + tokenC))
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
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private UUID registerUserAndGetId(String[] outToken) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String content = result.getResponse().getContentAsString();
        if (outToken != null) {
            outToken[0] = JsonPath.read(content, "$.accessToken");
        }
        return UUID.fromString(JsonPath.read(content, "$.userId"));
    }

    private void createExpense(String token, UUID groupId, UUID payerId, int amountCents, String description, List<UUID> participantIds) throws Exception {
        StringBuilder participantsJson = new StringBuilder("[");
        for (int i = 0; i < participantIds.size(); i++) {
            if (i > 0) participantsJson.append(",");
            participantsJson.append("\"").append(participantIds.get(i)).append("\"");
        }
        participantsJson.append("]");

        mockMvc.perform(post("/api/v1/groups/" + groupId + "/expenses")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + payerId + "\",\"amountCents\":" + amountCents + ",\"description\":\"" + description + "\",\"participantIds\":" + participantsJson + "}"))
            .andExpect(status().isCreated());
    }

    private TestSetup createTwoMemberScenario() throws Exception {
        String[] tokenAHolder = new String[1];
        UUID userIdA = registerUserAndGetId(tokenAHolder);
        String tokenA = tokenAHolder[0];

        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Group\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID groupId = UUID.fromString(JsonPath.read(createResult.getResponse().getContentAsString(), "$.id"));
        String displayNameA = "UserA";

        UUID memberIdA = jdbcTemplate.queryForObject(
            "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
            UUID.class, groupId, userIdA);

        String[] tokenBHolder = new String[1];
        UUID userIdB = registerUserAndGetId(tokenBHolder);
        String displayNameB = "UserB";
        UUID memberIdB = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberIdB, groupId, userIdB, "approved", displayNameB, Timestamp.from(Instant.now()));

        return new TestSetup(groupId, tokenA, tokenBHolder[0], userIdA, userIdB, memberIdA, memberIdB, displayNameA, displayNameB);
    }

    private record TestSetup(
        UUID groupId,
        String tokenA,
        String tokenB,
        UUID userIdA,
        UUID userIdB,
        UUID memberIdA,
        UUID memberIdB,
        String displayNameA,
        String displayNameB
    ) {}
}
