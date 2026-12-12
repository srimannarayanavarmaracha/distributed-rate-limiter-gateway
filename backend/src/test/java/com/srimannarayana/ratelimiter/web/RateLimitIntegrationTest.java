package com.srimannarayana.ratelimiter.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.srimannarayana.ratelimiter.engine.LocalTokenBucketRateLimiterEngine;
import com.srimannarayana.ratelimiter.filter.RateLimitFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
    "RATELIMITER_ADMIN_USERNAME=test-admin",
    "RATELIMITER_ADMIN_PASSWORD=test-admin-password-123"
})
class RateLimitIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private RateLimitFilter rateLimitFilter;
    @Autowired private LocalTokenBucketRateLimiterEngine localEngine;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        localEngine.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
            .apply(springSecurity())
            .addFilters(rateLimitFilter)
            .build();
    }

    @Test
    void demoEndpointShouldEnforceSeededLimitAndReturn429WithHeaders() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/api/v1/demo/resource").header("X-Client-Id", "integration-user"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-RateLimit-Limit"))
                .andExpect(header().exists("X-RateLimit-Remaining"));
        }
        mockMvc.perform(get("/api/v1/demo/resource").header("X-Client-Id", "integration-user"))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    void administrativeEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/rules")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/metrics/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanCreateAndListRateLimitRules() throws Exception {
        String payload = """
            {
              "name": "payments-sliding-window",
              "pathPattern": "/api/v1/payments/**",
              "httpMethod": "POST",
              "capacity": 20,
              "refillTokensPerSecond": 2.0,
              "windowSeconds": 60,
              "algorithm": "SLIDING_WINDOW",
              "enabled": true
            }
            """;
        mockMvc.perform(post("/api/v1/rules").with(httpBasic("test-admin", "test-admin-password-123"))
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("payments-sliding-window"))
            .andExpect(jsonPath("$.algorithm").value("SLIDING_WINDOW"));

        mockMvc.perform(get("/api/v1/rules").with(httpBasic("test-admin", "test-admin-password-123")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));
    }

    @Test
    void invalidExtremeRuleValuesAreRejected() throws Exception {
        String payload = """
            {
              "name": "extreme-rule",
              "pathPattern": "/api/v1/demo/**",
              "httpMethod": "GET",
              "capacity": 1000000000,
              "refillTokensPerSecond": 1.0,
              "windowSeconds": 10,
              "algorithm": "TOKEN_BUCKET",
              "enabled": true
            }
            """;
        mockMvc.perform(post("/api/v1/rules").with(httpBasic("test-admin", "test-admin-password-123"))
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isBadRequest());
    }
}
