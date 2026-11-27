package com.allearning.backend.security;

import com.allearning.backend.auth.AuthRateLimiter;
import com.allearning.backend.auth.EmailVerificationTokenRepository;
import com.allearning.backend.auth.PasswordResetTokenRepository;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Critical path tests for:
 * 1. Registration role tampering prevention (role in body ignored -> always STUDENT)
 * 2. Rate limiting on /api/auth/register and /api/auth/forgot-password with 2-hop XFF spoofing resistance
 * 3. No password hash or password leakage on auth/student profile responses
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:criticalauthratelimittestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.auth.register.rate-limit-per-hour=3",
        "app.auth.forgot-password.rate-limit-per-hour=3",
        "app.security.trusted-proxy-hops=2",
        "server.forward-headers-strategy=framework"
})
public class CriticalAuthAndRateLimitTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired private AuthRateLimiter authRateLimiter;
    @Autowired private EmailVerificationTokenRepository emailVerificationTokenRepository;
    @Autowired private PasswordResetTokenRepository passwordResetTokenRepository;
    @Autowired private UserRepository userRepository;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();
        objectMapper = new ObjectMapper().findAndRegisterModules();
        authRateLimiter.reset();
        emailVerificationTokenRepository.deleteAll();
        passwordResetTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("POST /api/auth/register ignores role=ADMIN in request body and always creates STUDENT")
    void register_ignoresRoleInRequestBody_alwaysCreatesStudent() throws Exception {
        String payload = """
                {
                  "fullName": "Role Escalation Attempt",
                  "email": "attacker@example.com",
                  "password": "Password123!",
                  "phone": "+94771234567",
                  "role": "ADMIN",
                  "acceptTerms": true,
                  "termsVersion": "1.0"
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role", is("STUDENT")));

        User saved = userRepository.findByEmailIgnoreCase("attacker@example.com").orElseThrow();
        assertEquals(UserRole.STUDENT, saved.getRole());
    }

    @Test
    @DisplayName("POST /api/auth/register returns 429 + Retry-After after limit and resists spoofed X-Forwarded-For")
    void register_exceedingRateLimit_returns429WithRetryAfter_andSpoofedXffCannotBypass() throws Exception {
        String realClientIp = "203.0.113.88";
        String caddyIp = "172.18.0.5";

        for (int i = 1; i <= 3; i++) {
            String body = String.format("""
                    {
                      "fullName": "User %d",
                      "email": "reg%d@example.com",
                      "password": "Password123!",
                      "phone": "+9477123456%d",
                      "acceptTerms": true
                    }
                    """, i, i, i);

            mockMvc.perform(post("/api/auth/register")
                            .header("X-Forwarded-For", "spoof_" + i + ", " + realClientIp + ", " + caddyIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }

        // 4th attempt with a rotated spoofed prefix must still hit 429
        String fourthBody = """
                {
                  "fullName": "User 4",
                  "email": "reg4@example.com",
                  "password": "Password123!",
                  "phone": "+94771234564",
                  "acceptTerms": true
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .header("X-Forwarded-For", "spoof_rotated, " + realClientIp + ", " + caddyIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fourthBody))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("TOO_MANY_REQUESTS")));
    }

    @Test
    @DisplayName("POST /api/auth/forgot-password returns 429 + Retry-After after limit and resists spoofed X-Forwarded-For")
    void forgotPassword_exceedingRateLimit_returns429WithRetryAfter_andSpoofedXffCannotBypass() throws Exception {
        String realClientIp = "198.51.100.77";
        String caddyIp = "172.18.0.5";

        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/auth/forgot-password")
                            .header("X-Forwarded-For", "spoof_" + i + ", " + realClientIp + ", " + caddyIp)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"nobody@example.com\"}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/auth/forgot-password")
                        .header("X-Forwarded-For", "spoof_rotated, " + realClientIp + ", " + caddyIp)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code", is("TOO_MANY_REQUESTS")));
    }

    @Test
    @DisplayName("Auth register, login, and /api/auth/me never expose passwordHash or password fields")
    void authAndStudentProfileEndpoints_neverExposePasswordHash() throws Exception {
        String registerPayload = """
                {
                  "fullName": "Safe Student",
                  "email": "safe@example.com",
                  "password": "Password123!",
                  "phone": "+94771234567",
                  "acceptTerms": true
                }
                """;

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andReturn();
        String regJson = regResult.getResponse().getContentAsString();
        assertFalse(regJson.contains("passwordHash"), "register response must not contain passwordHash");
        assertFalse(regJson.contains("\"password\""), "register response must not contain password");

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"safe@example.com\",\"password\":\"Password123!\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String loginJson = loginResult.getResponse().getContentAsString();
        assertFalse(loginJson.contains("passwordHash"), "login response must not contain passwordHash");
        assertFalse(loginJson.contains("\"password\""), "login response must not contain password");

        JsonNode loginNode = objectMapper.readTree(loginJson);
        String token = loginNode.get("token").asText();

        MvcResult meResult = mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String meJson = meResult.getResponse().getContentAsString();
        assertFalse(meJson.contains("passwordHash"), "/api/auth/me must not contain passwordHash");
        assertFalse(meJson.contains("\"password\""), "/api/auth/me must not contain password");
    }
}
