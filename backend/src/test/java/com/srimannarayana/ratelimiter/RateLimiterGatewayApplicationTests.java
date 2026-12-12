package com.srimannarayana.ratelimiter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
    "RATELIMITER_ADMIN_USERNAME=test-admin",
    "RATELIMITER_ADMIN_PASSWORD=test-admin-password-123"
})
class RateLimiterGatewayApplicationTests {
    @Test
    void contextLoads() {
    }
}
