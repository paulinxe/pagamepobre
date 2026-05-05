package com.pagamepobre.api.functional.auth.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Full Spring context against the dev DB. No @Transactional — we need committed rows
// to verify post-registration DB state. Each test truncates tables for a clean slate.
@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class RegistrationControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";
    private static final String ALLOWED_ORIGIN = "http://localhost:3000";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        // refresh_tokens references users — truncate child first
        jdbcTemplate.execute("TRUNCATE TABLE invite_tokens, group_members, refresh_tokens, groups, users");
    }

    // --- Happy path ---

    @Test
    void happy_path_returns_201_with_uuid_user_id_non_empty_jwt_and_refresh_cookie() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.userId").isString())
            .andExpect(jsonPath("$.accessToken").isString())
            .andExpect(header().string("Set-Cookie", containsString("refresh_token=")))
            .andExpect(header().string("Set-Cookie", containsString("HttpOnly")))
            .andExpect(header().string("Set-Cookie", containsString("SameSite=Strict")))
            .andReturn();

        String userId = jsonPathValue(result, "userId");
        assertThatCode(() -> UUID.fromString(userId))
            .as("userId must be a valid UUID")
            .doesNotThrowAnyException();

        assertThat(jsonPathValue(result, "accessToken")).isNotBlank();

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, UUID.fromString(jsonPathValue(result, "userId")))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ?", Integer.class, UUID.fromString(jsonPathValue(result, "userId")))).isEqualTo(1);
    }

    @Test
    void happy_path_access_token_is_valid_jwt_with_user_id_as_subject() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String userId = jsonPathValue(result, "userId");
        String accessToken = jsonPathValue(result, "accessToken");

        String[] parts = accessToken.split("\\.");
        assertThat(parts).as("JWT must have 3 parts").hasSize(3);

        // base64url without padding — add padding before decoding
        String b64 = parts[1];
        b64 = b64 + "=".repeat((4 - b64.length() % 4) % 4);
        String payload = new String(Base64.getUrlDecoder().decode(b64), StandardCharsets.UTF_8);

        assertThat(payload).contains("\"sub\":\"" + userId + "\"");
        assertThat(payload).contains("\"iat\"");
        assertThat(payload).contains("\"exp\"");
    }

    @Test
    void happy_path_password_hash_is_bcrypt_prefixed() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated());

        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM users", String.class);
        assertThat(hash).startsWith("{bcrypt}");
    }

    @Test
    void happy_path_refresh_token_hash_is_not_plaintext() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).isNotNull();
        String refreshPlaintext = setCookie.substring(
            setCookie.indexOf("refresh_token=") + "refresh_token=".length(),
            setCookie.indexOf(";", setCookie.indexOf("refresh_token="))
        );

        String storedHash = jdbcTemplate.queryForObject("SELECT token_hash FROM refresh_tokens", String.class);
        assertThat(storedHash).isNotBlank();
        assertThat(storedHash).isNotEqualTo(refreshPlaintext);
    }

    // --- Validation errors ---

    @Test
    void malformed_user_id_returns_400_login_failed() throws Exception {
        // "some-id" is not a UUID — triggers returning-user branch but fails UUID parse → LOGIN_FAILED
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":\"some-id\",\"password\":\"ValidPass123!\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
            .andExpect(jsonPath("$.message").exists())
            .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void empty_password_returns_400_with_validation_error_and_field_detail() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.message").value("Request validation failed"))
            .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    @Test
    void missing_password_returns_400_with_validation_error_and_field_detail() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    @Test
    void short_password_returns_400_with_validation_error_and_field_detail() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"short1\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    @Test
    void too_long_password_returns_400_with_validation_error_and_field_detail() throws Exception {
        String password65 = "a".repeat(65);
        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + password65 + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.details[0].field").value("password"));
    }

    // --- CORS ---

    @Test
    void cors_preflight_from_allowed_origin_returns_cors_headers() throws Exception {
        mockMvc.perform(request(HttpMethod.OPTIONS, "/api/v1/register")
                .header("Origin", ALLOWED_ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Content-Type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    void cors_actual_request_from_allowed_origin_returns_cors_headers() throws Exception {
        mockMvc.perform(post("/api/v1/register")
                .header("Origin", ALLOWED_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andExpect(header().string("Access-Control-Allow-Origin", ALLOWED_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    // --- Security ---

    @Test
    void unknown_api_route_without_jwt_returns_401_unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/anything"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void actuator_health_returns_200_unauthenticated() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk());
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
