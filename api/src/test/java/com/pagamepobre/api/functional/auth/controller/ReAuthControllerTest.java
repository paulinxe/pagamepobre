package com.pagamepobre.api.functional.auth.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Full Spring context against the dev DB. No @Transactional — tests rely on committed rows.
// Tables are truncated before each test for a clean slate.
@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class ReAuthControllerTest {

    private static final String VALID_PASSWORD = "ValidPass123!";
    private static final String VALID_PASSWORD_JSON = "{\"password\":\"" + VALID_PASSWORD + "\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        jdbcTemplate.execute("TRUNCATE TABLE invite_tokens, group_members, refresh_tokens, groups, users");
    }

    // AC #10(a): register new user → re-auth with same credentials → 200, same userId,
    // new JWT, Set-Cookie, prior refresh rows revoked, one new active row.
    @Test
    void happy_path_returns_200_same_user_id_new_jwt_and_refresh_cookie() throws Exception {
        MvcResult register = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String userId = jsonPathValue(register, "userId");

        MvcResult reAuth = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"password\":\"" + VALID_PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.userId").value(userId))
            .andExpect(jsonPath("$.accessToken").isString())
            .andExpect(header().string("Set-Cookie", containsString("refresh_token=")))
            .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
            .andExpect(header().string("Set-Cookie", containsString("SameSite=Strict")))
            .andReturn();

        assertThat(jsonPathValue(reAuth, "accessToken")).isNotBlank();
        assertThat(jsonPathValue(reAuth, "userId")).isEqualTo(userId);

        // Make sure the access token is valid
        String accessToken = jsonPathValue(reAuth, "accessToken");
        String[] parts = accessToken.split("\\.");
        assertThat(parts).as("JWT must have 3 parts").hasSize(3);

        String b64 = parts[1];
        b64 = b64 + "=".repeat((4 - b64.length() % 4) % 4);
        String payload = new String(Base64.getUrlDecoder().decode(b64), StandardCharsets.UTF_8);

        assertThat(payload).contains("\"sub\":\"" + userId + "\"");
        assertThat(payload).contains("\"iat\"");
        assertThat(payload).contains("\"exp\"");
    }

    @Test
    void happy_path_prior_refresh_rows_revoked_and_single_new_active_row_in_db() throws Exception {
        MvcResult register = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String userId = jsonPathValue(register, "userId");

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"password\":\"" + VALID_PASSWORD + "\"}"))
            .andExpect(status().isOk());

        UUID uuidUserId = UUID.fromString(userId);

        // All previously-active tokens must be revoked (revoked_at IS NOT NULL)
        int revokedCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NOT NULL",
            Integer.class, uuidUserId);
        assertThat(revokedCount).as("prior refresh tokens must be revoked").isGreaterThanOrEqualTo(1);

        // Exactly one active (non-revoked) token remains — the freshly issued one
        int activeCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
            Integer.class, uuidUserId);
        assertThat(activeCount).as("exactly one active refresh token after re-auth").isEqualTo(1);
    }

    @Test
    void happy_path_no_new_user_row_inserted() throws Exception {
        MvcResult register = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String userId = jsonPathValue(register, "userId");

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"password\":\"" + VALID_PASSWORD + "\"}"))
            .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class))
            .as("re-auth must not insert a new user row").isEqualTo(1);
    }

    // AC #10(b): wrong password for real userId → 400, LOGIN_FAILED
    @Test
    void wrong_password_returns_400_login_failed() throws Exception {
        MvcResult register = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String userId = jsonPathValue(register, "userId");

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + userId + "\",\"password\":\"WrongPass999!\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
            .andExpect(jsonPath("$.message").exists())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    // AC #10(c): unknown UUID + valid-length password → same 400 LOGIN_FAILED code as (b)
    @Test
    void unknown_user_id_returns_same_400_login_failed_as_wrong_password() throws Exception {
        String randomUuid = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + randomUuid + "\",\"password\":\"ValidPass123!\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
            .andExpect(jsonPath("$.message").exists())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    // AC #10(d): malformed userId (not UUID) → 400, must not 201 or 200
    @Test
    void malformed_user_id_returns_400_must_not_succeed() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"not-a-uuid-at-all\",\"password\":\"ValidPass123!\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
    }

    // AC #6: blank userId falls through to first-visit branch → 201
    @Test
    void blank_user_id_falls_through_to_first_visit_branch_returns_201() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"\",\"password\":\"ValidPass123!\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.userId").isString());
    }

    // AC #6: userId + missing/blank password → 400 VALIDATION_ERROR
    @Test
    void user_id_with_blank_password_returns_400_validation_error() throws Exception {
        String randomUuid = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"" + randomUuid + "\",\"password\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    // Extracts a top-level string field from the JSON response body.
    private static String jsonPathValue(MvcResult result, String field) throws Exception {
        String content = result.getResponse().getContentAsString();
        String prefix = "\"" + field + "\":\"";
        int start = content.indexOf(prefix) + prefix.length();
        int end = content.indexOf("\"", start);
        return content.substring(start, end);
    }
}
