package com.allearning.backend.ai;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.ai.config.AiConfig;
import com.allearning.backend.ai.dto.AiCallOptions;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.ai.guard.AiPiiGuard;
import com.allearning.backend.ai.guard.AiPromptBuilder;
import com.allearning.backend.ai.provider.AiProvider;
import com.allearning.backend.ai.provider.AiProviderResponse;
import com.allearning.backend.ai.provider.OpenAiCompatibleProvider;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.ai.service.AiService;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
import com.allearning.backend.learning.generation.service.QuestionGenerationJobService;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import com.allearning.backend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aisafetytestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.ai.provider=mock",
        "app.ai.enabled=false",
        "app.ai.global-daily-call-cap=2",
        "app.ai.daily-cap-timezone=America/Los_Angeles"
})
public class AiSafetyValvesIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy springSecurityFilterChain;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private ChapterRepository chapterRepository;

    @Autowired
    private ChapterDocumentRepository documentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AiConfig aiConfig;

    @Autowired
    private QuestionGenerationJobService jobService;

    private MockMvc mockMvc;
    private String adminToken;
    private Long adminId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        userRepository.deleteAll();
        User admin = new User(
                "Admin Safety",
                "admin-safety@example.com",
                passwordEncoder.encode("Password123!"),
                "0771234567",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);
        adminId = admin.getUserId();
        adminToken = jwtService.generateToken(admin);
    }

    @Test
    @DisplayName("Kill Switch Off: GET /api/ai/status returns available = false")
    void testAiStatusAvailableFalseWhenDisabled() throws Exception {
        mockMvc.perform(get("/api/ai/status")
                        .header(org.springframework.http.HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.provider").value("mock"));
    }

    @Test
    @DisplayName("Kill Switch Off: AiService.call throws AiUnavailableException AI_DISABLED and saves 0 usage logs")
    void testAiServiceThrowsWhenDisabled() {
        AiProvider mockProvider = mock(AiProvider.class);
        AiUsageLogRepository mockUsageRepo = mock(AiUsageLogRepository.class);
        AiService service = new AiService(mockProvider, aiConfig, new AiPiiGuard(), new AiPromptBuilder(), mockUsageRepo);

        AiUnavailableException ex = assertThrows(AiUnavailableException.class, () ->
                service.call(AiFeature.EXPLANATION_GENERATION, 1L, "sys", "user", AiCallOptions.defaults())
        );

        assertEquals("AI_DISABLED", ex.getErrorCode());
        verify(mockProvider, never()).generateCompletion(any(), any(), any(), any(), any());
        verify(mockUsageRepo, never()).save(any());
    }

    @Test
    @DisplayName("Kill Switch Off: QuestionGenerationJobService rejects job creation with 409 Conflict")
    void testJobCreationRejectedWhenAiDisabled() {
        Subject subject = new Subject("Combined Mathematics", "Syllabus");
        subject = subjectRepository.save(subject);

        Chapter chapter = new Chapter(subject, "Safety Chapter", 1, "Desc");
        chapter = chapterRepository.save(chapter);

        ChapterDocument doc = new ChapterDocument(
                chapter.getChapterId(),
                "Test Doc",
                "test.pdf",
                "application/pdf",
                1024L,
                "docs/test/" + UUID.randomUUID() + ".pdf",
                adminId,
                false
        );
        doc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        doc.setExtractedText("Some valid excerpt text for extraction.");
        doc = documentRepository.save(doc);

        JobStartRequest req = new JobStartRequest(
                doc.getId(),
                5,
                "EN"
        );

        Long chapterId = chapter.getChapterId();
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                jobService.startJob(chapterId, req, adminId)
        );

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertTrue(ex.getReason().contains("AI features are globally disabled"));
    }

    @Test
    @DisplayName("Daily Cap Reached: AiService throws AI_DAILY_CAP_REACHED and saves 0 usage logs")
    void testDailyCapReachedThrows() {
        AiConfig enabledConfig = mock(AiConfig.class);
        when(enabledConfig.isEnabled()).thenReturn(true);
        when(enabledConfig.getGlobalDailyCallCap()).thenReturn(2);
        when(enabledConfig.getDailyCapTimezone()).thenReturn("America/Los_Angeles");

        AiProvider mockProvider = mock(AiProvider.class);
        AiUsageLogRepository mockUsageRepo = mock(AiUsageLogRepository.class);
        when(mockUsageRepo.countByCreatedAtBetween(any(), any())).thenReturn(2L);

        AiService service = new AiService(mockProvider, enabledConfig, new AiPiiGuard(), new AiPromptBuilder(), mockUsageRepo);

        AiUnavailableException ex = assertThrows(AiUnavailableException.class, () ->
                service.call(AiFeature.EXPLANATION_GENERATION, 1L, "sys", "user", AiCallOptions.defaults())
        );

        assertEquals("AI_DAILY_CAP_REACHED", ex.getErrorCode());
        verify(mockProvider, never()).generateCompletion(any(), any(), any(), any(), any());
        verify(mockUsageRepo, never()).save(any());
    }

    @Test
    @DisplayName("Provider Pacing Throttle: enforces min interval between requests")
    @SuppressWarnings("unchecked")
    void testProviderPacingThrottle() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResponse = mock(HttpResponse.class);
        when(mockResponse.statusCode()).thenReturn(200);
        when(mockResponse.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"test result\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}");
        doReturn(mockResponse).when(mockClient).send(any(HttpRequest.class), any());

        long minInterval = 200L;
        OpenAiCompatibleProvider provider = new OpenAiCompatibleProvider(
                "https://api.openai.com/v1",
                "test-key",
                "gpt-4o-mini",
                minInterval,
                2,
                10L,
                mockClient
        );

        provider.generateCompletion(AiFeature.EXPLANATION_GENERATION, "sys", "prompt 1", 100, Duration.ofSeconds(5));
        long t1 = System.currentTimeMillis();
        provider.generateCompletion(AiFeature.EXPLANATION_GENERATION, "sys", "prompt 2", 100, Duration.ofSeconds(5));
        long t2 = System.currentTimeMillis();

        assertTrue((t2 - t1) >= 100L, "Second request must be spaced by at least minInterval");
    }

    @Test
    @DisplayName("Provider Retry on 429: succeeds on retry with backoff")
    @SuppressWarnings("unchecked")
    void testProviderRetriesOnRateLimit() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);

        HttpResponse<String> response429 = mock(HttpResponse.class);
        when(response429.statusCode()).thenReturn(429);
        when(response429.body()).thenReturn("{\"error\": \"Rate limit exceeded\"}");
        java.net.http.HttpHeaders headers429 = java.net.http.HttpHeaders.of(Map.of("Retry-After", List.of("1")), (k, v) -> true);
        when(response429.headers()).thenReturn(headers429);

        HttpResponse<String> response200 = mock(HttpResponse.class);
        when(response200.statusCode()).thenReturn(200);
        when(response200.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"success after retry\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}");

        doReturn(response429)
                .doReturn(response200)
                .when(mockClient).send(any(HttpRequest.class), any());

        OpenAiCompatibleProvider provider = new OpenAiCompatibleProvider(
                "https://api.openai.com/v1",
                "test-key",
                "gpt-4o-mini",
                0L,
                2,
                10L,
                mockClient
        );

        AiProviderResponse resp = provider.generateCompletion(AiFeature.EXPLANATION_GENERATION, "sys", "prompt", 100, Duration.ofSeconds(5));
        assertEquals("success after retry", resp.content());
        verify(mockClient, times(2)).send(any(HttpRequest.class), any());
    }

    @Test
    @DisplayName("Provider Fast Fail on 401: does not retry on client errors")
    @SuppressWarnings("unchecked")
    void testProviderFailsFastOn401() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);

        HttpResponse<String> response401 = mock(HttpResponse.class);
        when(response401.statusCode()).thenReturn(401);
        when(response401.body()).thenReturn("{\"error\": \"Invalid API key\"}");

        doReturn(response401).when(mockClient).send(any(HttpRequest.class), any());

        OpenAiCompatibleProvider provider = new OpenAiCompatibleProvider(
                "https://api.openai.com/v1",
                "bad-key",
                "gpt-4o-mini",
                0L,
                3,
                10L,
                mockClient
        );

        AiUnavailableException ex = assertThrows(AiUnavailableException.class, () ->
                provider.generateCompletion(AiFeature.EXPLANATION_GENERATION, "sys", "prompt", 100, Duration.ofSeconds(5))
        );

        assertTrue(ex.getMessage().contains("401"));
        verify(mockClient, times(1)).send(any(HttpRequest.class), any());
    }
}
