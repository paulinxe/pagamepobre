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
class GhostMemberControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        com.pagamepobre.api.functional.TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void approved_member_can_add_ghost_member_returns_201() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");

        MvcResult result = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"María\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andExpect(jsonPath("$.displayName").value("María"))
            .andReturn();

        String ghostId = jsonPathValue(result, "id");

        String userId = jdbcTemplate.queryForObject(
            "SELECT user_id FROM group_members WHERE id = ? AND group_id = ?",
            String.class, UUID.fromString(ghostId), UUID.fromString(groupId));
        assertThat(userId).isNull();

        String status = jdbcTemplate.queryForObject(
            "SELECT status FROM group_members WHERE id = ? AND group_id = ?",
            String.class, UUID.fromString(ghostId), UUID.fromString(groupId));
        assertThat(status).isEqualTo("approved");
    }

    @Test
    void ghost_member_appears_in_roster_with_null_user_id() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();

        String ghostId = jsonPathValue(ghostResult, "id");

        mockMvc.perform(get("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.members").isArray())
            .andExpect(jsonPath("$.members.length()").value(2));

        // Verify Offline Bob's entry exists and matches
        String content = mockMvc.perform(get("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertThat(content).contains("\"displayName\":\"Offline Bob\"");
        assertThat(content).doesNotContainPattern("\"userId\":\"[^\"]+\",\"displayName\":\"Offline Bob\"");
    }

    @Test
    void invite_preview_includes_unlinked_members() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        String tokenB = registerAndGetToken();
        mockMvc.perform(get("/api/v1/invites/" + inviteToken)
                .header("Authorization", "Bearer " + tokenB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unlinkedMembers").isArray())
            .andExpect(jsonPath("$.unlinkedMembers.length()").value(1))
            .andExpect(jsonPath("$.unlinkedMembers[0].id").value(ghostId))
            .andExpect(jsonPath("$.unlinkedMembers[0].displayName").value("Offline Bob"));
    }

    @Test
    void claiming_ghost_member_via_invite_returns_200_approved() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        MvcResult registerResultB = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();
        String tokenB = jsonPathValue(registerResultB, "accessToken");
        String userIdB = jsonPathValue(registerResultB, "userId");

        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("approved"));

        String storedUserId = jdbcTemplate.queryForObject(
            "SELECT user_id::text FROM group_members WHERE id = ?",
            String.class, UUID.fromString(ghostId));
        assertThat(storedUserId).isEqualTo(userIdB);
    }

    @Test
    void claimed_ghost_no_longer_appears_in_unlinked_members() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isOk());

        String tokenC = registerAndGetToken();
        mockMvc.perform(get("/api/v1/invites/" + inviteToken)
                .header("Authorization", "Bearer " + tokenC))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.unlinkedMembers").isArray())
            .andExpect(jsonPath("$.unlinkedMembers.length()").value(0));
    }

    @Test
    void claiming_already_claimed_ghost_returns_409() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isOk());

        String tokenC = registerAndGetToken();
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenC)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("GHOST_MEMBER_ALREADY_CLAIMED"));
    }

    @Test
    void caller_already_approved_cannot_claim_ghost() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        // User A (creator) is already approved — cannot claim ghost
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ALREADY_MEMBER"));
    }

    @Test
    void caller_pending_cannot_claim_ghost() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");
        String inviteToken = getInviteToken(tokenA, groupId);

        MvcResult ghostResult = mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String ghostId = jsonPathValue(ghostResult, "id");

        String tokenB = registerAndGetToken();
        // User B requests join (pending)
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/join")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"PendingUser\"}"))
            .andExpect(status().isCreated());

        // User B tries to claim ghost — has pending join
        mockMvc.perform(post("/api/v1/invites/" + inviteToken + "/claim")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + ghostId + "\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PENDING_JOIN_EXISTS"));
    }

    @Test
    void non_member_cannot_add_ghost_returns_403() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");

        String tokenB = registerAndGetToken();
        mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenB)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void duplicate_display_name_returns_409_display_name_taken() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");

        mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"María\"}"))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .header("Authorization", "Bearer " + tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"María\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DISPLAY_NAME_TAKEN"));
    }

    @Test
    void unauthenticated_add_ghost_returns_401() throws Exception {
        String tokenA = registerAndGetToken();
        String groupId = createGroup(tokenA, "Mi Grupo", "UserA");

        mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Offline Bob\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_claim_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/invites/some-token/claim")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + UUID.randomUUID() + "\"}"))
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

    private String createGroup(String token, String name, String displayName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/groups")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"displayName\":\"" + displayName + "\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        return jsonPathValue(result, "id");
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
