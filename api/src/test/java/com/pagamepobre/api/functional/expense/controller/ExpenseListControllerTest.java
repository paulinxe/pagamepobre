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

@SpringBootTest(properties = {
    "app.jwt.secret=test-secret-at-least-32-bytes-ok!",
    "app.rate-limit.write.capacity=200",
    "app.rate-limit.write.refill-per-minute=200"
})
@AutoConfigureMockMvc
class ExpenseListControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void empty_group_returns_200_with_empty_items() throws Exception {
        TestSetup setup = createThreeMemberScenario();

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isArray())
            .andExpect(jsonPath("$.items.length()").value(0))
            .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void fewer_than_page_size_returns_all_no_cursor() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 1000, "Lunch", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 2000, "Dinner", List.of(setup.memberIdA, setup.memberIdB));
        createExpense(setup.tokenA, setup.groupId, setup.memberIdB, 500, "Coffee", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));

        MvcResult result = mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.nextCursor").isEmpty())
            .andReturn();

        // Verify ordering: newest first (created_at DESC)
        String content = result.getResponse().getContentAsString();
        List<String> descriptions = JsonPath.read(content, "$.items[*].description");
        assertThat(descriptions).containsExactly("Coffee", "Dinner", "Lunch");
    }

    @Test
    void exactly_page_size_returns_all_no_cursor() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        // Create exactly 20 expenses
        for (int i = 0; i < 20; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, (i + 1) * 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB));
        }

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(20))
            .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void more_than_page_size_returns_page_with_cursor() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        // Create 21 expenses
        for (int i = 0; i < 21; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, (i + 1) * 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB));
        }

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(20))
            .andExpect(jsonPath("$.nextCursor").isNotEmpty());
    }

    @Test
    void cursor_returns_next_page() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        // Create 5 expenses
        for (int i = 0; i < 5; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, (i + 1) * 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));
        }

        // pageSize=3 → first page
        MvcResult firstPage = mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .param("pageSize", "3")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.nextCursor").isNotEmpty())
            .andReturn();

        String cursor = JsonPath.read(firstPage.getResponse().getContentAsString(), "$.nextCursor");

        // Second page with cursor
        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .param("pageSize", "3")
                .param("cursor", cursor)
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void full_sequential_pages_cover_all_items_exactly_once() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        // Create 7 expenses
        for (int i = 0; i < 7; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, (i + 1) * 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));
        }

        java.util.Set<String> seenIds = new java.util.HashSet<>();
        String cursor = null;
        int[] pageSizes = {3, 3, 1};
        int pageIndex = 0;

        while (true) {
            var request = get("/api/v1/groups/" + setup.groupId + "/expenses")
                .param("pageSize", "3");
            if (cursor != null) {
                request.param("cursor", cursor);
            }

            MvcResult result = mockMvc.perform(request.header("Authorization", "Bearer " + setup.tokenA))
                .andExpect(status().isOk())
                .andReturn();

            String content = result.getResponse().getContentAsString();
            List<String> ids = JsonPath.read(content, "$.items[*].id");
            assertThat(ids.size()).isEqualTo(pageSizes[pageIndex]);
            for (String id : ids) {
                assertThat(seenIds).doesNotContain(id);
                seenIds.add(id);
            }

            String nextCursor = JsonPath.read(content, "$.nextCursor");
            if (nextCursor == null) {
                break;
            }
            cursor = nextCursor;
            pageIndex++;
        }

        assertThat(seenIds).hasSize(7);
    }

    @Test
    void page_size_clamped_to_50() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        // Create 55 expenses
        for (int i = 0; i < 55; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, (i + 1) * 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB));
        }

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .param("pageSize", "100")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(50))
            .andExpect(jsonPath("$.nextCursor").isNotEmpty());
    }

    @Test
    void get_without_bearer_returns_401() throws Exception {
        mockMvc.perform(get("/api/v1/groups/" + UUID.randomUUID() + "/expenses"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void get_by_non_member_returns_403() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        String tokenD = registerAndGetToken();

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + tokenD))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void payer_display_name_matches_group_members_display_name() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 1000, "Lunch", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));

        MvcResult result = mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andReturn();

        String content = result.getResponse().getContentAsString();
        String payerDisplayName = JsonPath.read(content, "$.items[0].payerDisplayName");
        assertThat(payerDisplayName).isEqualTo(setup.displayNameA);
    }

    @Test
    void participant_ids_match_expense_participants() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 1000, "Lunch", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));

        MvcResult result = mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andReturn();

        String content = result.getResponse().getContentAsString();
        List<String> participantIds = JsonPath.read(content, "$.items[0].participantIds");
        assertThat(participantIds).containsExactlyInAnyOrder(
            setup.memberIdA.toString(), setup.memberIdB.toString(), setup.memberIdC.toString());
    }

    @Test
    void total_amount_cents_is_zero_when_group_has_no_expenses() throws Exception {
        TestSetup setup = createThreeMemberScenario();

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalAmountCents").value(0));
    }

    @Test
    void total_amount_cents_is_sum_of_all_expenses() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 1000, "Lunch", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));
        createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 2000, "Dinner", List.of(setup.memberIdA, setup.memberIdB));
        createExpense(setup.tokenA, setup.groupId, setup.memberIdB, 500, "Coffee", List.of(setup.memberIdA, setup.memberIdB, setup.memberIdC));

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalAmountCents").value(3500));
    }

    @Test
    void total_amount_cents_covers_all_expenses_across_pages() throws Exception {
        TestSetup setup = createThreeMemberScenario();
        for (int i = 0; i < 25; i++) {
            createExpense(setup.tokenA, setup.groupId, setup.memberIdA, 100, "Expense " + i, List.of(setup.memberIdA, setup.memberIdB));
        }

        mockMvc.perform(get("/api/v1/groups/" + setup.groupId + "/expenses")
                .param("pageSize", "3")
                .header("Authorization", "Bearer " + setup.tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalAmountCents").value(2500));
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

    private TestSetup createThreeMemberScenario() throws Exception {
        // User A (creator)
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

        // User B (approved member)
        String[] tokenBHolder = new String[1];
        UUID userIdB = registerUserAndGetId(tokenBHolder);
        UUID memberIdB = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberIdB, groupId, userIdB, "approved", "UserB", Timestamp.from(Instant.now()));

        // User C (approved member)
        String[] tokenCHolder = new String[1];
        UUID userIdC = registerUserAndGetId(tokenCHolder);
        UUID memberIdC = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberIdC, groupId, userIdC, "approved", "UserC", Timestamp.from(Instant.now()));

        return new TestSetup(groupId, tokenA, tokenBHolder[0], tokenCHolder[0], userIdA, userIdB, userIdC, memberIdA, memberIdB, memberIdC, displayNameA);
    }

    private record TestSetup(
        UUID groupId,
        String tokenA,
        String tokenB,
        String tokenC,
        UUID userIdA,
        UUID userIdB,
        UUID userIdC,
        UUID memberIdA,
        UUID memberIdB,
        UUID memberIdC,
        String displayNameA
    ) {}
}