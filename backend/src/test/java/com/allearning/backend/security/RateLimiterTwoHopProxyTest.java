package com.allearning.backend.security;

import com.allearning.backend.auth.AuthRateLimiter;
import com.allearning.backend.auth.LoginRequest;
import com.allearning.backend.communication.dto.ContactMessageRequest;
import com.allearning.backend.communication.repository.ContactMessageRepository;
import com.allearning.backend.communication.service.ContactRateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for 2-hop proxy configuration (Caddy -> nginx -> backend).
 * <p>
 * With {@code app.security.trusted-proxy-hops=2}, {@code X-Forwarded-For} contains:
 * {@code [optional_spoofed_prefix, real_client_ip, caddy_proxy_ip]}
 * where nginx appends Caddy's container IP as the rightmost entry.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ratelimiter2hoptestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.contact.rate-limit-per-hour=5",
        "app.auth.login.rate-limit-per-hour=15",
        "server.forward-headers-strategy=framework",
        // Caddy -> nginx -> backend = 2 hops
        "app.security.trusted-proxy-hops=2"
})
public class RateLimiterTwoHopProxyTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @Autowired
    private ContactRateLimiter contactRateLimiter;

    @Autowired
    private ContactMessageRepository contactMessageRepository;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();
        objectMapper = new ObjectMapper().findAndRegisterModules();

        authRateLimiter.reset();
        contactRateLimiter.reset();
        contactMessageRepository.deleteAll();
    }

    @Test
    @DisplayName("Integration (hops=2): rotating spoofed XFF prefix cannot bypass contact rate limit behind Caddy -> nginx")
    void testSpoofedXffPrefixCannotBypassContactRateLimitWithTwoHops() throws Exception {
        String realClientIp = "203.0.113.77";
        String caddyContainerIp = "172.18.0.5";

        ContactMessageRequest request = new ContactMessageRequest(
                "Eve Attacker",
                "eve@example.com",
                "+94771234999",
                "Attempting 2-hop XFF spoofing",
                null
        );
        String requestJson = objectMapper.writeValueAsString(request);

        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(post("/api/contact")
                            .header("X-Forwarded-For", "spoofed_" + i + ", " + realClientIp + ", " + caddyContainerIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isCreated());
        }

        // 6th attempt with a new spoofed leftmost IP must still be blocked for realClientIp
        mockMvc.perform(post("/api/contact")
                        .header("X-Forwarded-For", "spoofed_rotated, " + realClientIp + ", " + caddyContainerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    @DisplayName("Integration (hops=2): two real clients sharing the same Caddy proxy IP are rate-limited independently")
    void testDistinctClientsBehindSameCaddyProxyAreCountedSeparately() throws Exception {
        String clientIp1 = "198.51.100.11";
        String clientIp2 = "198.51.100.22";
        String caddyContainerIp = "172.18.0.5";

        LoginRequest loginRequest = new LoginRequest("someone@example.com", "WrongPassword123!");
        String requestJson = objectMapper.writeValueAsString(loginRequest);

        for (int i = 1; i <= 15; i++) {
            final int attempt = i;
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", "spoof_" + attempt + ", " + clientIp1 + ", " + caddyContainerIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().is4xxClientError())
                    .andExpect(result -> assertNotEquals(429, result.getResponse().getStatus(),
                            "Attempt " + attempt + " should not be 429 yet"));
        }

        // Client 1 exhausted -> 429
        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "spoof_new, " + clientIp1 + ", " + caddyContainerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("TOO_MANY_REQUESTS")));

        // Client 2 behind the same Caddy proxy IP -> NOT blocked
        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", clientIp2 + ", " + caddyContainerIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(result -> assertNotEquals(429, result.getResponse().getStatus(),
                        "Distinct clientIp2 behind same Caddy IP must not be blocked"));
    }
}
