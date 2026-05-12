package com.pagamepobre.api.functional.ratelimit.controller;

import com.pagamepobre.api.functional.TestDbTruncator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "app.jwt.secret=test-secret-at-least-32-bytes-ok!",
    "app.rate-limit.read.capacity=2",
    "app.rate-limit.read.refill-per-minute=2",
    "app.rate-limit.auth-strict.capacity=2",
    "app.rate-limit.auth-strict.refill-per-minute=2",
    "app.rate-limit.write.capacity=2",
    "app.rate-limit.write.refill-per-minute=2"
})
@AutoConfigureMockMvc
class RateLimitFilterTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncate() {
        TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void read_tier_returns_429_after_capacity_exhausted() throws Exception {
        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(get("/api/v1/groups")
                .header("Authorization", "Bearer invalid-but-doesnt-matter-for-rate-limit-test"))
            .andExpect(status().isTooManyRequests())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
            .andExpect(jsonPath("$.message").isString())
            .andExpect(header().string("Retry-After", notNullValue()));
    }

    @Test
    void auth_strict_tier_returns_429_after_capacity_exhausted() throws Exception {
        String body = "{\"password\":\"ValidPass123!\"}";

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    void options_preflight_never_consumes_tokens_and_passes_through() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .options("/api/v1/groups")
                    .header("Origin", "http://localhost:3000")
                    .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().is(org.hamcrest.Matchers.not(429)));
        }
    }

    @Test
    void x_forwarded_for_isolates_buckets_per_ip() throws Exception {
        String groupBody = "{\"name\":\"test\"}";

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.1"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "10.0.0.2"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));
    }

    @Test
    void x_forwarded_for_comma_list_uses_first_ip() throws Exception {
        String groupBody = "{\"name\":\"test\"}";

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1, 172.16.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1"))
            .andExpect(status().is(org.hamcrest.Matchers.not(429)));

        mockMvc.perform(post("/api/v1/groups")
                .contentType(MediaType.APPLICATION_JSON)
                .content(groupBody)
                .header("X-Forwarded-For", "20.0.0.1, 172.16.0.1"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }
}
