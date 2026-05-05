package com.pagamepobre.api.functional.auth.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockCookie;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class RefreshControllerTest {

    private static final String VALID_PASSWORD_JSON = "{\"password\":\"ValidPass123!\"}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncateTables() {
        jdbcTemplate.execute("TRUNCATE TABLE invite_tokens, group_members, refresh_tokens, groups, users");
    }

    @Test
    void happy_path_returns_200_with_new_access_token_and_new_refresh_cookie() throws Exception {
        MvcResult registerResult = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String firstCookieValue = extractCookieValue(registerResult, "refresh_token");

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .cookie(new MockCookie("refresh_token", firstCookieValue)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").isString())
            .andReturn();

        String newCookieHeader = refreshResult.getResponse().getHeader("Set-Cookie");
        assertThat(newCookieHeader).contains("refresh_token=");
        assertThat(newCookieHeader).contains("HttpOnly");
        assertThat(newCookieHeader).contains("SameSite=Strict");

        String newCookieValue = extractCookieValue(refreshResult, "refresh_token");
        assertThat(newCookieValue).isNotEqualTo(firstCookieValue);

        // DB shows rotation: 2 rows, old one revoked
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens", Integer.class)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL", Integer.class)).isEqualTo(1);
    }

    @Test
    void stale_refresh_cookie_after_rotation_returns_401_and_revokes_entire_family() throws Exception {
        MvcResult registerResult = mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(VALID_PASSWORD_JSON))
            .andExpect(status().isCreated())
            .andReturn();

        String firstCookieValue = extractCookieValue(registerResult, "refresh_token");

        // First refresh rotates the token
        mockMvc.perform(post("/api/v1/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .cookie(new MockCookie("refresh_token", firstCookieValue)))
            .andExpect(status().isOk());

        // Reuse the old (now superseded) cookie → theft detection
        mockMvc.perform(post("/api/v1/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .cookie(new MockCookie("refresh_token", firstCookieValue)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
            .andExpect(jsonPath("$.message").exists());

        // All tokens in the family must be revoked
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL", Integer.class)).isEqualTo(0);
    }

    @Test
    void missing_refresh_cookie_returns_401() throws Exception {
        mockMvc.perform(post("/api/v1/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"))
            .andExpect(jsonPath("$.message").exists());
    }

    private static String extractCookieValue(MvcResult result, String cookieName) {
        String setCookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(setCookie).as("Set-Cookie header must be present").isNotNull();
        String prefix = cookieName + "=";
        int start = setCookie.indexOf(prefix) + prefix.length();
        int end = setCookie.indexOf(";", start);
        return end > 0 ? setCookie.substring(start, end) : setCookie.substring(start);
    }
}
