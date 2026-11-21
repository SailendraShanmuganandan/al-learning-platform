package com.allearning.backend.learning;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.dto.BulkExplanationRequest;
import com.allearning.backend.learning.dto.MistakeExplanationRequest;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.generation.config.QuestionGenerationConfig;
import com.allearning.backend.learning.generation.dto.RawGeneratedQuestion;
import com.allearning.backend.learning.generation.validator.QuestionGenerationValidator;
import com.allearning.backend.learning.generation.validator.ValidationResult;
import com.allearning.backend.learning.repository.*;
import com.allearning.backend.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:explanationfeaturestestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.storage.type=local",
        "app.storage.documents-dir=target/test-uploads/documents",
        "app.ai.provider=mock",
        "app.generation.scheduler-enabled=false",
        "app.ai.student-features-enabled=false"
})
public class QuestionExplanationFeaturesIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private ChapterRepository chapterRepository;
    @Autowired private ChapterTopicRepository chapterTopicRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionOptionRepository questionOptionRepository;
    @Autowired private AiUsageLogRepository aiUsageLogRepository;
    @Autowired private QuestionGenerationValidator questionGenerationValidator;
    @Autowired private QuestionGenerationConfig questionGenerationConfig;
    private ObjectMapper objectMapper = new ObjectMapper();

    private MockMvc mockMvc;
    private User admin;
    private User student;
    private String adminToken;
    private String studentToken;
    private Chapter chapter;
    private Quiz quiz;
    private Question questionWithExplanation;
    private Question questionWithoutExplanation;
    private Question approvedQuestionWithoutExplanation;
    private QuestionOption optionA;
    private QuestionOption optionB;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(springSecurityFilterChain)
                .build();

        String suffix = UUID.randomUUID().toString().substring(0, 8);

        admin = new User("admin_" + suffix + "@example.com", passwordEncoder.encode("Password123!"), "Admin", "User", UserRole.ADMIN, AccountStatus.ACTIVE);
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);
        adminToken = "Bearer " + jwtService.generateToken(admin);

        student = new User("student_" + suffix + "@example.com", passwordEncoder.encode("Password123!"), "Student", "User", UserRole.STUDENT, AccountStatus.ACTIVE);
        student.setEmailVerified(true);
        student = userRepository.save(student);
        studentToken = "Bearer " + jwtService.generateToken(student);

        Subject subject = subjectRepository.save(new Subject("Physics " + suffix, "Physics desc"));
        chapter = chapterRepository.save(new Chapter(subject, "Mechanics " + suffix, 1, "Mechanics desc"));

        ChapterTopic topic = chapterTopicRepository.save(new ChapterTopic(chapter.getChapterId(), "Kinematics " + suffix));

        quiz = new Quiz();
        quiz.setChapterId(chapter.getChapterId());
        quiz.setTitle("Quiz " + suffix);
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz = quizRepository.save(quiz);

        // Q1: PENDING, with explanation
        questionWithExplanation = new Question();
        questionWithExplanation.setQuizId(quiz.getQuizId());
        questionWithExplanation.setQuestionText("What is acceleration?");
        questionWithExplanation.setTopicId(topic.getTopicId());
        questionWithExplanation.setDifficulty(QuestionDifficulty.EASY);
        questionWithExplanation.setLanguage("EN");
        questionWithExplanation.setStatus(QuestionStatus.PENDING);
        questionWithExplanation.setSource(QuestionSource.MANUAL);
        questionWithExplanation.setExplanation("Acceleration is the rate of change of velocity with time.");
        questionWithExplanation.setCreatedBy(admin.getUserId());
        questionRepository.save(questionWithExplanation);

        optionA = new QuestionOption("Rate of change of velocity", 1, true);
        optionA.setQuestion(questionWithExplanation);
        questionOptionRepository.save(optionA);

        optionB = new QuestionOption("Rate of change of distance", 2, false);
        optionB.setQuestion(questionWithExplanation);
        questionOptionRepository.save(optionB);

        // Q2: PENDING, without explanation
        questionWithoutExplanation = new Question();
        questionWithoutExplanation.setQuizId(quiz.getQuizId());
        questionWithoutExplanation.setQuestionText("What is velocity?");
        questionWithoutExplanation.setTopicId(topic.getTopicId());
        questionWithoutExplanation.setDifficulty(QuestionDifficulty.EASY);
        questionWithoutExplanation.setLanguage("EN");
        questionWithoutExplanation.setStatus(QuestionStatus.PENDING);
        questionWithoutExplanation.setSource(QuestionSource.AI);
        questionWithoutExplanation.setExplanation(null);
        questionWithoutExplanation.setCreatedBy(admin.getUserId());
        questionRepository.save(questionWithoutExplanation);

        QuestionOption opt2A = new QuestionOption("Displacement per time", 1, true);
        opt2A.setQuestion(questionWithoutExplanation);
        questionOptionRepository.save(opt2A);

        QuestionOption opt2B = new QuestionOption("Speed only", 2, false);
        opt2B.setQuestion(questionWithoutExplanation);
        questionOptionRepository.save(opt2B);

        // Q3: APPROVED, without explanation
        approvedQuestionWithoutExplanation = new Question();
        approvedQuestionWithoutExplanation.setQuizId(quiz.getQuizId());
        approvedQuestionWithoutExplanation.setQuestionText("What is force?");
        approvedQuestionWithoutExplanation.setTopicId(topic.getTopicId());
        approvedQuestionWithoutExplanation.setDifficulty(QuestionDifficulty.MEDIUM);
        approvedQuestionWithoutExplanation.setLanguage("EN");
        approvedQuestionWithoutExplanation.setStatus(QuestionStatus.APPROVED);
        approvedQuestionWithoutExplanation.setSource(QuestionSource.MANUAL);
        approvedQuestionWithoutExplanation.setExplanation(null);
        approvedQuestionWithoutExplanation.setCreatedBy(admin.getUserId());
        questionRepository.save(approvedQuestionWithoutExplanation);

        QuestionOption opt3A = new QuestionOption("Mass times acceleration", 1, true);
        opt3A.setQuestion(approvedQuestionWithoutExplanation);
        questionOptionRepository.save(opt3A);

        QuestionOption opt3B = new QuestionOption("Mass per volume", 2, false);
        opt3B.setQuestion(approvedQuestionWithoutExplanation);
        questionOptionRepository.save(opt3B);
    }

    @AfterEach
    void tearDown() {
        questionOptionRepository.deleteAll();
        questionRepository.deleteAll();
        quizRepository.deleteAll();
        chapterTopicRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        aiUsageLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("A1: When student features are OFF, mistake explanation endpoint returns 404")
    void testMistakeExplanationDisabledReturns404() throws Exception {
        MistakeExplanationRequest request = new MistakeExplanationRequest(optionB.getOptionId());

        mockMvc.perform(post("/api/questions/{id}/mistake-explanation", questionWithExplanation.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("A1: When student features are OFF, advice endpoints return empty/disabled")
    void testAdviceDisabledReturnsEmpty() throws Exception {
        mockMvc.perform(get("/api/me/learning/advice")
                        .header(HttpHeaders.AUTHORIZATION, studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.advice").value(nullValue()));

        mockMvc.perform(get("/api/me/study-advice")
                        .header(HttpHeaders.AUTHORIZATION, studentToken))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("A1: GET /api/ai/status indicates studentFeaturesEnabled: false")
    void testAiStatusIndicatesStudentFeaturesDisabled() throws Exception {
        mockMvc.perform(get("/api/ai/status")
                        .header(HttpHeaders.AUTHORIZATION, studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentFeaturesEnabled").value(false));
    }

    @Test
    @DisplayName("A3: Admin on-demand single explanation suggestion returns suggestion and does NOT save to DB")
    void testAdminSingleExplanationSuggestionDoesNotModifyQuestion() throws Exception {
        mockMvc.perform(post("/api/admin/questions/{id}/generate-explanation", questionWithoutExplanation.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestion").isNotEmpty());

        // Verify Question in DB still has null explanation
        Question refreshed = questionRepository.findById(questionWithoutExplanation.getQuestionId()).orElseThrow();
        assertNull(refreshed.getExplanation());

        // Verify logged as EXPLANATION_GENERATION
        assertTrue(aiUsageLogRepository.findAll().stream()
                .anyMatch(l -> l.getFeature() == AiFeature.EXPLANATION_GENERATION));
    }

    @Test
    @DisplayName("A3: Admin bulk explanation generation updates PENDING questions without explanation and skips others")
    void testAdminBulkExplanationGeneration() throws Exception {
        BulkExplanationRequest request = new BulkExplanationRequest(List.of(
                questionWithoutExplanation.getQuestionId(),
                questionWithExplanation.getQuestionId(),
                approvedQuestionWithoutExplanation.getQuestionId()
        ));

        mockMvc.perform(post("/api/admin/questions/bulk-generate-explanations")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated", hasSize(1)))
                .andExpect(jsonPath("$.updated[0]").value(questionWithoutExplanation.getQuestionId()))
                .andExpect(jsonPath("$.skipped", hasSize(2)));

        // Verify DB update
        Question refreshed = questionRepository.findById(questionWithoutExplanation.getQuestionId()).orElseThrow();
        assertNotNull(refreshed.getExplanation());
        assertFalse(refreshed.getExplanation().isBlank());
    }

    @Test
    @DisplayName("A3: Filter missingExplanation=true returns only questions without explanation")
    void testMissingExplanationFilter() throws Exception {
        mockMvc.perform(get("/api/admin/chapters/{chapterId}/questions", chapter.getChapterId())
                        .param("missingExplanation", "true")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].questionId", containsInAnyOrder(
                        questionWithoutExplanation.getQuestionId().intValue(),
                        approvedQuestionWithoutExplanation.getQuestionId().intValue()
                )));

        mockMvc.perform(get("/api/admin/chapters/{chapterId}/questions", chapter.getChapterId())
                        .param("missingExplanation", "false")
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(questionWithExplanation.getQuestionId()));
    }

    @Test
    @DisplayName("A2: QuestionGenerationValidator validates explanation presence and max length")
    void testQuestionGenerationValidatorEnforcesExplanationRules() {
        String docText = com.allearning.backend.learning.generation.validator.QuestionTextNormalizer.normalize(
                "Force is the product of mass and acceleration according to Newton.");
        List<String> validOptions = List.of("Mass * accel", "Mass / accel", "Accel / mass", "Mass + accel");

        // 1. Valid question with explanation passes
        RawGeneratedQuestion valid = new RawGeneratedQuestion(
                "What is force?",
                validOptions,
                0,
                "The correct option is right because Newton defined F = ma.",
                "Kinematics",
                "EASY",
                "Force is the product of mass and acceleration"
        );
        ValidationResult res1 = questionGenerationValidator.validate(valid, docText, Set.of(), Set.of());
        assertTrue(res1.valid(), "Expected valid but got: " + res1.rejectionReason());

        // 2. Empty explanation rejected when requireExplanation is true
        RawGeneratedQuestion emptyExpl = new RawGeneratedQuestion(
                "What is force?",
                validOptions,
                0,
                "   ",
                "Kinematics",
                "EASY",
                "Force is the product of mass and acceleration"
        );
        ValidationResult res2 = questionGenerationValidator.validate(emptyExpl, docText, Set.of(), Set.of());
        assertFalse(res2.valid());
        assertTrue(res2.rejectionReason().contains("explanation is required"));

        // 3. Over-length explanation rejected (>1200 characters)
        String overLengthExpl = "a".repeat(1201);
        RawGeneratedQuestion overExpl = new RawGeneratedQuestion(
                "What is force?",
                validOptions,
                0,
                overLengthExpl,
                "Kinematics",
                "EASY",
                "Force is the product of mass and acceleration"
        );
        ValidationResult res3 = questionGenerationValidator.validate(overExpl, docText, Set.of(), Set.of());
        assertFalse(res3.valid());
        assertTrue(res3.rejectionReason().contains("exceeds maximum length"));
    }
}
