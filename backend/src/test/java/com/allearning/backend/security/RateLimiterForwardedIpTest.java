package com.allearning.backend.security;

import com.allearning.backend.auth.AuthRateLimiter;
import com.allearning.backend.auth.LoginRequest;
import com.allearning.backend.common.util.ClientIpHelper;
import com.allearning.backend.communication.dto.ContactMessageRequest;
import com.allearning.backend.communication.repository.ContactMessageRepository;
import com.allearning.backend.communication.service.ContactRateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests for real-client-IP extraction and rate limiting with trusted proxy hops.
 * <p>
 * The outer class runs with {@code TRUSTED_PROXY_HOPS=1} (nginx in front).
 * A nested inner class tests pure-unit extraction with any hops value via the static overload.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ratelimiterforwardedtestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.contact.rate-limit-per-hour=5",
        "app.auth.login.rate-limit-per-hour=15",
        "server.forward-headers-strategy=framework",
        // Simulate nginx in front: take rightmost XFF entry as the trustworthy client IP
        "app.security.trusted-proxy-hops=1"
})
public class RateLimiterForwardedIpTest {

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

    // -------------------------------------------------------------------------
    // Unit tests — static overload, no Spring context needed
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("ClientIpHelper static extraction unit tests")
    class ClientIpHelperUnitTests {

        @Test
        @DisplayName("hops=1: single XFF entry (nginx-appended real IP) → that entry is returned")
        void hops1_singleEntry() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "203.0.113.195");
            // parts=["203.0.113.195"], len=1, targetIndex=max(0,1-1)=0 → "203.0.113.195"
            assertEquals("203.0.113.195", ClientIpHelper.extractClientIp(req, 1));
        }

        @Test
        @DisplayName("hops=1: forged prefix + nginx-appended real IP → real IP (rightmost) is returned")
        void hops1_forgedPrefixPlusRealIp() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "1.2.3.4, 203.0.113.195");
            // parts=["1.2.3.4","203.0.113.195"], len=2, targetIndex=max(0,2-1)=1 → "203.0.113.195"
            assertEquals("203.0.113.195", ClientIpHelper.extractClientIp(req, 1));
        }

        @Test
        @DisplayName("hops=1: deep chain (multiple forged + nginx-appended) → rightmost only")
        void hops1_deepChain() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "5.6.7.8, 1.2.3.4, 203.0.113.195");
            // parts len=3, targetIndex=max(0,3-1)=2 → "203.0.113.195" (nginx-appended)
            assertEquals("203.0.113.195", ClientIpHelper.extractClientIp(req, 1));
        }

        @Test
        @DisplayName("hops=2: TLS proxy + nginx → second from right is chosen")
        void hops2_tlsProxyPlusNginx() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "client, real_client, nginx_proxy");
            // parts len=3, targetIndex=max(0,3-2)=1 → "real_client"
            assertEquals("real_client", ClientIpHelper.extractClientIp(req, 2));
        }

        @Test
        @DisplayName("hops=2: fewer entries than hops → leftmost entry is used")
        void hops2_fewerEntriesThanHops() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "203.0.113.1");
            // parts len=1, targetIndex=max(0,1-2)=0 → "203.0.113.1" (leftmost, only entry)
            assertEquals("203.0.113.1", ClientIpHelper.extractClientIp(req, 2));
        }

        @Test
        @DisplayName("hops=0 (dev): XFF header present but ignored → getRemoteAddr() used")
        void hops0_ignoresXff() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Forwarded-For", "1.2.3.4");
            req.setRemoteAddr("127.0.0.1");
            assertEquals("127.0.0.1", ClientIpHelper.extractClientIp(req, 0));
        }

        @Test
        @DisplayName("hops=0 (dev): X-Real-IP present but ignored → getRemoteAddr() used")
        void hops0_ignoresXRealIp() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Real-IP", "198.51.100.42");
            req.setRemoteAddr("127.0.0.1");
            assertEquals("127.0.0.1", ClientIpHelper.extractClientIp(req, 0));
        }

        @Test
        @DisplayName("hops=1: XFF missing, X-Real-IP present → X-Real-IP is returned")
        void hops1_xRealIpFallback() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.addHeader("X-Real-IP", "198.51.100.42");
            assertEquals("198.51.100.42", ClientIpHelper.extractClientIp(req, 1));
        }

        @Test
        @DisplayName("hops=1: no forwarded headers → getRemoteAddr() used")
        void hops1_noHeadersFallbackToRemoteAddr() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.setRemoteAddr("192.168.1.10");
            assertEquals("192.168.1.10", ClientIpHelper.extractClientIp(req, 1));
        }

        @Test
        @DisplayName("null request → 'unknown' returned regardless of hops")
        void nullRequest_returnsUnknown() {
            assertEquals("unknown", ClientIpHelper.extractClientIp(null, 0));
            assertEquals("unknown", ClientIpHelper.extractClientIp(null, 1));
        }

        @Test
        @DisplayName("remoteAddr blank → 'unknown' returned")
        void blankRemoteAddr_returnsUnknown() {
            MockHttpServletRequest req = new MockHttpServletRequest();
            req.setRemoteAddr("");
            assertEquals("unknown", ClientIpHelper.extractClientIp(req, 0));
        }
    }

    // -------------------------------------------------------------------------
    // Integration tests — Spring context, hops=1 (nginx scenario)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Integration (hops=1): forged XFF prefix + nginx-appended real IP → rate-limited by real IP; rotating forgeries do NOT reset the limit")
    void testForgedPrefixDoesNotBypassRateLimit() throws Exception {
        // The real client is "real_client_ip"; nginx appends it as the rightmost XFF entry.
        // The client rotates the forged left part to try to dodge the limiter.
        String realClientIp = "203.0.113.50";

        ContactMessageRequest request = new ContactMessageRequest(
                "Eve Attacker",
                "eve@example.com",
                "+94771234999",
                "Test message to bypass rate limit",
                null
        );
        String requestJson = objectMapper.writeValueAsString(request);

        // 5 submissions succeed (limit is 5); forged prefix changes each time but real IP stays same
        for (int i = 1; i <= 5; i++) {
            final int attempt = i;
            mockMvc.perform(post("/api/contact")
                            .header("X-Forwarded-For", "forged_" + attempt + ", " + realClientIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isCreated());
        }

        // 6th attempt: different forged prefix, same nginx-appended real IP → still 429
        mockMvc.perform(post("/api/contact")
                        .header("X-Forwarded-For", "forged_rotated, " + realClientIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
    }

    @Test
    @DisplayName("Integration (hops=1): two distinct real IPs (nginx-appended) are counted separately; only the exhausted IP gets 429")
    void testAuthRateLimitingWithForwardedHeaders() throws Exception {
        String ip1 = "198.51.100.1";
        String ip2 = "198.51.100.2";
        String directIp = "192.168.1.50";

        LoginRequest loginRequest = new LoginRequest("someone@example.com", "WrongPassword123!");
        String requestJson = objectMapper.writeValueAsString(loginRequest);

        // IP 1: 15 attempts, each with a different forged prefix but ip1 always nginx-appended
        for (int i = 1; i <= 15; i++) {
            final int attempt = i;
            mockMvc.perform(post("/api/auth/login")
                            .header("X-Forwarded-For", "forge_" + attempt + ", " + ip1)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().is4xxClientError())
                    .andExpect(result -> {
                        int code = result.getResponse().getStatus();
                        org.junit.jupiter.api.Assertions.assertNotEquals(429, code,
                                "Attempt " + attempt + " should not be 429 yet");
                    });
        }

        // IP 1: 16th attempt → 429 Too Many Requests
        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "forge_extra, " + ip1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("TOO_MANY_REQUESTS")));

        // IP 2: Different nginx-appended IP → NOT blocked (counted separately)
        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "forge_a, " + ip2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(result -> {
                    int code = result.getResponse().getStatus();
                    org.junit.jupiter.api.Assertions.assertNotEquals(429, code,
                            "Different IP2 should not receive 429");
                });

        // Direct request without XFF → uses remoteAddr, NOT blocked (different bucket)
        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr(directIp);
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(result -> {
                    int code = result.getResponse().getStatus();
                    org.junit.jupiter.api.Assertions.assertNotEquals(429, code,
                            "Direct client without forwarded header should not receive 429");
                });
    }

    @Test
    @DisplayName("Integration (hops=1): contact form limiter counts nginx-appended IPs separately; direct remoteAddr is a separate bucket")
    void testContactRateLimitingWithForwardedHeaders() throws Exception {
        String clientIpA = "203.0.113.10";
        String clientIpB = "203.0.113.20";
        String directIp = "10.0.0.99";

        ContactMessageRequest request = new ContactMessageRequest(
                "Jane Doe",
                "jane@example.com",
                "+94771234567",
                "Inquiry about ICT advanced syllabus",
                null
        );
        String requestJson = objectMapper.writeValueAsString(request);

        // Client A: 5 submissions succeed (limit is 5); forged prefix irrelevant
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(post("/api/contact")
                            .header("X-Forwarded-For", "forged, " + clientIpA)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson))
                    .andExpect(status().isCreated());
        }

        // Client A: 6th → 429
        mockMvc.perform(post("/api/contact")
                        .header("X-Forwarded-For", "forged, " + clientIpA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Client B: different nginx-appended IP → NOT blocked
        mockMvc.perform(post("/api/contact")
                        .header("X-Forwarded-For", "forged, " + clientIpB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated());

        // Direct request without XFF → uses remoteAddr → NOT blocked
        mockMvc.perform(post("/api/contact")
                        .with(req -> {
                            req.setRemoteAddr(directIp);
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated());
    }
}
