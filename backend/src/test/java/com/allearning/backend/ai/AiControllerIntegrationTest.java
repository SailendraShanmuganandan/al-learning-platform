package com.allearning.backend.ai;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.provider.MockAiProvider;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aicontrollertestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.ai.provider=mock",
        "app.ai.mock.fail=false"
})
public class AiControllerIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AiUsageLogRepository usageLogRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MockAiProvider mockAiProvider;

    private MockMvc mockMvc;
    private String adminToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        mockAiProvider.setFailMode(false);
        usageLogRepository.deleteAll();
        userRepository.deleteAll();

        User adminUser = new User("AI Admin", "aiadmin@example.com", passwordEncoder.encode("Password123!"), "0771234567", UserRole.ADMIN, AccountStatus.ACTIVE);
        adminUser.setEmailVerified(true);
        adminUser = userRepository.save(adminUser);
        adminToken = jwtService.generateToken(adminUser);

        User studentUser = new User("AI Student", "aistudent@example.com", passwordEncoder.encode("Password123!"), "0777654321", UserRole.STUDENT, AccountStatus.ACTIVE);
        studentUser.setEmailVerified(true);
        studentUser = userRepository.save(studentUser);
        studentToken = jwtService.generateToken(studentUser);
    }

    @AfterEach
    void tearDown() {
        mockAiProvider.setFailMode(false);
    }

    @Test
    @DisplayName("GET /api/ai/status: requires authentication (401 when anonymous)")
    void statusEndpointRequiresAuth() throws Exception {
        mockMvc.perform(get("/api/ai/status"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/ai/status: authenticated student receives {available: true, provider: 'mock'}, never exposing keys or internal URLs")
    void statusEndpointReturnsSafeDescriptor() throws Exception {
        mockMvc.perform(get("/api/ai/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(true)))
                .andExpect(jsonPath("$.provider", is("mock")))
                .andExpect(jsonPath("$.apiKey").doesNotExist())
                .andExpect(jsonPath("$.baseUrl").doesNotExist())
                .andExpect(jsonPath("$.model").doesNotExist());
    }

    @Test
    @DisplayName("GET /api/ai/status: reflects failure mode when mock provider fails")
    void statusEndpointReflectsFailureMode() throws Exception {
        mockAiProvider.setFailMode(true);

        mockMvc.perform(get("/api/ai/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available", is(false)))
                .andExpect(jsonPath("$.provider", is("mock")));
    }

    @Test
    @DisplayName("GET /api/admin/ai-usage: returns 401 for anonymous and 403 for student")
    void usageEndpointProtectedByRole() throws Exception {
        // Anonymous
        mockMvc.perform(get("/api/admin/ai-usage"))
                .andExpect(status().isUnauthorized());

        // Student
        mockMvc.perform(get("/api/admin/ai-usage")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/admin/ai-usage: ADMIN receives usage report with metrics and configured limits; never returns key")
    void adminCanAccessUsageReport() throws Exception {
        // Seed some usage logs
        usageLogRepository.save(new AiUsageLog(null, AiFeature.QUESTION_GENERATION, 200, 100));
        usageLogRepository.save(new AiUsageLog(1L, AiFeature.CHATBOT, 50, 25));
        usageLogRepository.save(new AiUsageLog(1L, AiFeature.MISTAKE_EXPLANATION, 80, 40));

        mockMvc.perform(get("/api/admin/ai-usage")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeProvider", is("mock")))
                .andExpect(jsonPath("$.configuredLimits.chatbotPerDay", notNullValue()))
                .andExpect(jsonPath("$.configuredLimits.mistakeExplanationPerDay", notNullValue()))
                .andExpect(jsonPath("$.configuredLimits.studyAdviceMinIntervalMinutes", notNullValue()))
                .andExpect(jsonPath("$.summary.totalCalls", is(3)))
                .andExpect(jsonPath("$.summary.totalInputTokens", is(330)))
                .andExpect(jsonPath("$.summary.totalOutputTokens", is(165)))
                .andExpect(jsonPath("$.summary.callsByFeature.QUESTION_GENERATION", is(1)))
                .andExpect(jsonPath("$.summary.callsByFeature.CHATBOT", is(1)))
                .andExpect(jsonPath("$.dailyUsage", hasSize(greaterThanOrEqualTo(1))))
                // Verify no secrets or sensitive keys leaked
                .andExpect(jsonPath("$.apiKey").doesNotExist())
                .andExpect(jsonPath("$.key").doesNotExist())
                .andExpect(jsonPath("$.secret").doesNotExist());
    }
}
