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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class InviteControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    // --- GET /api/v1/invites/{token} ---

    @Test
    void get_invite_preview_with_valid_token_returns_200_with_group_data() throws Exception {
        // User A creates a group and gets invite token
        String tokenA = registerAndGetToken();
        MvcResult createResult = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mi Grupo\",\"displayName\":\"UserA\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String groupId = jsonPathValue(createResult, "id");

        MvcResult inviteResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andReturn();
        String inviteToken = jsonPathValue(inviteResult, "token");

        // User B gets preview
        String tokenB = registerAndGetToken();
        mockMvc.perform(get("/api/v1/invites/" + inviteToken)
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.groupId").value(groupId))
            .andExpect(jsonPath("$.groupName").value("Mi Grupo"))
            .andExpect(jsonPath("$.unlinkedMembers").isArray())
            .andExpect(jsonPath("$.unlinkedMembers.length()").value(0));
    }

    @Test
    void get_invite_preview_without_bearer_returns_401() throws Exception {
        mockMvc.perform(get("/api/v1/invites/some-token"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void get_invite_preview_with_unknown_token_returns_404() throws Exception {
        String token = registerAndGetToken();
        mockMvc.perform(get("/api/v1/invites/unknown-token-12345")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- POST /api/v1/invites/{token}/join ---

    @Test
    void post_join_with_valid_token_returns_201_and_creates_pending_member() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenBValue = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));

        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenBValue)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("pending"));

        // Verify DB row
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE group_id = ? AND user_id = ? AND status = 'pending' AND display_name = ?",
            Integer.class, UUID.fromString(groupId), userIdB, "Ana")).isEqualTo(1);
    }

    @Test
    void post_join_repeat_by_same_user_returns_200_idempotent() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenBValue = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));

        // First join
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenBValue)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isCreated());

        // Second join — idempotent
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenBValue)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("pending"));

        // Still only one row
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM group_members WHERE group_id = ? AND user_id = ?",
            Integer.class, UUID.fromString(groupId), userIdB)).isEqualTo(1);
    }

    @Test
    void post_join_by_already_approved_member_returns_409_already_member() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"UserA\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));
    }

    @Test
    void post_join_with_taken_display_name_returns_409_display_name_taken() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        // User B joins as "Ana"
        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isCreated());

        // User C tries same name
        String tokenC = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenC)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DISPLAY_NAME_TAKEN"));
    }

    @Test
    void post_join_with_taken_display_name_case_insensitive_returns_409_display_name_taken() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        // User B joins as "Ana"
        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isCreated());

        // User C tries same name with different case and whitespace
        String tokenC = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenC)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"  ana  \"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DISPLAY_NAME_TAKEN"));
    }

    @Test
    void post_join_without_bearer_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/invites/some-token/join")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void post_join_with_unknown_token_returns_404() throws Exception {
        String token = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/unknown-token/join")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Ana\"}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void post_join_with_one_char_display_name_returns_400_validation_error() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"X\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void post_join_trims_display_name_before_storing() throws Exception {
        String tokenA = registerAndGetToken();
        MvcResult createResult = createGroup(tokenA, "Mi Grupo", "UserA");
        String groupId = jsonPathValue(createResult, "id");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenBValue = jsonPathValue(registerResultB, "accessToken");
        UUID userIdB = UUID.fromString(jsonPathValue(registerResultB, "userId"));

        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenBValue)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"  Ana  \"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("pending"));

        // Verify trimmed display name in DB
        String storedName = jdbcTemplate.queryForObject(
            "SELECT display_name FROM group_members WHERE group_id = ? AND user_id = ?",
            String.class, UUID.fromString(groupId), userIdB);
        assertThat(storedName).isEqualTo("Ana");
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

    private MvcResult createGroup(String token, String name, String displayName) throws Exception {
        return mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"displayName\":\"" + displayName + "\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    }

    private String getInviteToken(String token, String groupId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + groupId + "/invites")
                .header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andReturn();
        return jsonPathValue(result, "token");
    }

    private static String jsonPathValue(MvcResult result, String field) throws Exception {
        String content = result.getResponse().getContentAsString();
        String prefix = "\"" + field + "\":\"";
        int start = content.indexOf(prefix) + prefix.length();
        int end = content.indexOf("\"", start);
        return content.substring(start, end);
    }
}
