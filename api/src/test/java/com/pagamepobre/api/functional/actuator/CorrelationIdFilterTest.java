package com.pagamepobre.api.functional.actuator;

import com.pagamepobre.api.functional.TestDbTruncator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jwt.secret=test-secret-at-least-32-bytes-ok!")
@AutoConfigureMockMvc
class CorrelationIdFilterTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void truncate() {
        TestDbTruncator.truncateAll(jdbcTemplate);
    }

    @Test
    void response_contains_generated_correlation_id_when_none_sent() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Correlation-Id",
                matchesPattern("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")));
    }

    @Test
    void response_echoes_client_supplied_correlation_id() throws Exception {
        mockMvc.perform(get("/actuator/health")
                .header("X-Correlation-Id", "my-trace-id"))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Correlation-Id", "my-trace-id"));
    }
}
