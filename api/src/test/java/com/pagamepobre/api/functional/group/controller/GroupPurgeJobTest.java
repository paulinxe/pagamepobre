package com.pagamepobre.api.functional.group.controller;

import com.pagamepobre.api.group.service.GroupPurgeJob;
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
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class GroupPurgeJobTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired GroupPurgeJob groupPurgeJob;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void purge_deletes_expired_group_and_all_children() throws Exception {
        MvcResult regResult = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String token = jsonPathValue(regResult, "accessToken");
        UUID userId = UUID.fromString(jsonPathValue(regResult, "userId"));

        UUID groupId = createGroupAndGetId(token, "Expired Group");

        UUID memberId1 = jdbcTemplate.queryForObject(
            "SELECT id FROM group_members WHERE group_id = ? AND user_id = ?",
            UUID.class, groupId, userId);

        // Register second user and add as approved member for 2-participant expense
        MvcResult regResult2 = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        UUID userId2 = UUID.fromString(jsonPathValue(regResult2, "userId"));

        UUID memberId2 = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO group_members (id, group_id, user_id, status, display_name, joined_at) VALUES (?, ?, ?, ?, ?, ?)",
            memberId2, groupId, userId2, "approved", "Member2", Timestamp.from(Instant.now()));

        String idempotencyKey = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/groups/" + groupId + "/expenses")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"payerId\":\"" + memberId1 + "\",\"amountCents\":5000,\"description\":\"Test expense\",\"participantIds\":[\"" + memberId1 + "\",\"" + memberId2 + "\"]}"))
            .andExpect(status().isCreated());

        jdbcTemplate.update("UPDATE groups SET ends_at = ? WHERE id = ?",
            Timestamp.from(Instant.now().minus(1, ChronoUnit.DAYS)), groupId);

        groupPurgeJob.purgeExpiredGroups();

        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM groups WHERE id = ?", Integer.class, groupId)).isEqualTo(0);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM expenses WHERE group_id = ?", Integer.class, groupId)).isEqualTo(0);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE group_id = ?", Integer.class, groupId)).isEqualTo(0);
    }

    @Test
    void purge_does_not_delete_active_group() throws Exception {
        String token = registerAndGetToken();
        UUID groupId = createGroupAndGetId(token, "Active Group");

        groupPurgeJob.purgeExpiredGroups();

        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM groups WHERE id = ?", Integer.class, groupId)).isEqualTo(1);
    }

    // --- Helpers ---

    private UUID createGroupAndGetId(String token, String groupName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + groupName + "\",\"displayName\":\"Creator\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andReturn();
        return UUID.fromString(jsonPathValue(result, "id"));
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
}
