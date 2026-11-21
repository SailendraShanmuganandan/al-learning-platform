package com.allearning.backend.learning;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import com.allearning.backend.ai.provider.MockAiProvider;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.dto.QuestionOptionRequest;
import com.allearning.backend.learning.dto.QuestionUpdateRequest;
import com.allearning.backend.learning.dto.MistakeExplanationRequest;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.repository.*;
import com.allearning.backend.learning.service.QuestionService;
import com.allearning.backend.learning.service.RecommendationService;
import com.allearning.backend.learning.service.StudyAdviceService;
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

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:studentaifeaturestestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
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
        "app.ai.rate-limit.mistake-explanation-per-day=3",
        "app.ai.rate-limit.study-advice-min-interval-minutes=60",
        "app.ai.student-features-enabled=true"
})
public class StudentAiFeaturesIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired private UserRepository userRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private ChapterRepository chapterRepository;
    @Autowired private ChapterTopicRepository topicRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionOptionRepository questionOptionRepository;
    @Autowired private QuizAnswerRepository quizAnswerRepository;
    @Autowired private QuizAttemptRepository quizAttemptRepository;
    @Autowired private DiagnosticAssessmentRepository diagnosticAssessmentRepository;
    @Autowired private DiagnosticAssessmentAnswerRepository diagnosticAssessmentAnswerRepository;
    @Autowired private AiExplanationCacheRepository aiExplanationCacheRepository;
    @Autowired private StudentAiAdviceRepository studentAiAdviceRepository;
    @Autowired private AiUsageLogRepository aiUsageLogRepository;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private QuestionService questionService;
    @Autowired private StudyAdviceService studyAdviceService;
    @Autowired private RecommendationService recommendationService;
    @Autowired private MockAiProvider mockAiProvider;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper = new ObjectMapper();

    private User student;
    private String studentToken;
    private User unverifiedStudent;
    private String unverifiedToken;
    private User admin;
    private String adminToken;

    private Chapter chapter;
    private ChapterTopic topic;
    private Quiz quiz;
    private Question question;
    private QuestionOption optionA;
    private QuestionOption optionB;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        mockAiProvider.setFailMode(false);

        // Seed Users
        student = createAndSaveUser("student-" + UUID.randomUUID() + "@example.com", UserRole.STUDENT, true, AccountStatus.ACTIVE);
        studentToken = "Bearer " + jwtService.generateToken(student);

        unverifiedStudent = createAndSaveUser("unverified-" + UUID.randomUUID() + "@example.com", UserRole.STUDENT, false, AccountStatus.ACTIVE);
        unverifiedToken = "Bearer " + jwtService.generateToken(unverifiedStudent);

        admin = createAndSaveUser("admin-" + UUID.randomUUID() + "@example.com", UserRole.ADMIN, true, AccountStatus.ACTIVE);
        adminToken = "Bearer " + jwtService.generateToken(admin);

        // Academic Seed
        Subject subject = subjectRepository.save(new Subject("Physics", "Physics desc"));
        chapter = chapterRepository.save(new Chapter(subject, "Mechanics", 1, "Mechanics desc"));
        topic = topicRepository.save(new ChapterTopic(chapter.getChapterId(), "Kinematics"));

        quiz = new Quiz();
        quiz.setChapterId(chapter.getChapterId());
        quiz.setTitle("Mechanics Quiz");
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz = quizRepository.save(quiz);

        // Question Seed
        question = new Question();
        question.setQuizId(quiz.getQuizId());
        question.setTopicId(topic.getTopicId());
        question.setQuestionText("What is the acceleration due to gravity on Earth?");
        question.setDifficulty(QuestionDifficulty.MEDIUM);
        question.setLanguage("EN");
        question.setStatus(QuestionStatus.APPROVED);
        question.setExplanation("Gravity near Earth's surface is approximately 9.8 m/s^2.");
        question.setCreatedBy(admin.getUserId());
        question.setSource(QuestionSource.MANUAL);
        question = questionRepository.save(question);

        optionA = new QuestionOption("9.8 m/s^2", 1, true);
        question.addOption(optionA);

        optionB = new QuestionOption("15.2 m/s^2", 2, false);
        question.addOption(optionB);

        question = questionRepository.save(question);
        optionA = question.getOptions().get(0);
        optionB = question.getOptions().get(1);
    }

    @AfterEach
    void tearDown() {
        mockAiProvider.setFailMode(false);
        aiUsageLogRepository.deleteAll();
        aiExplanationCacheRepository.deleteAll();
        studentAiAdviceRepository.deleteAll();
        quizAnswerRepository.deleteAll();
        quizAttemptRepository.deleteAll();
        diagnosticAssessmentAnswerRepository.deleteAll();
        diagnosticAssessmentRepository.deleteAll();
        questionOptionRepository.deleteAll();
        questionRepository.deleteAll();
        quizRepository.deleteAll();
        topicRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();
    }

    private User createAndSaveUser(String email, UserRole role, boolean verified, AccountStatus status) {
        User u = new User(
                "Test " + role.name(),
                email,
                passwordEncoder.encode("Password123!"),
                "0771234567",
                role,
                status
        );
        u.setEmailVerified(verified);
        return userRepository.save(u);
    }

    private void recordStudentIncorrectAnswer(User studentUser, Question q, QuestionOption incorrectOpt) {
        QuizAttempt attempt = new QuizAttempt();
        attempt.setUserId(studentUser.getUserId());
        attempt.setQuizId(q.getQuizId());
        attempt.setAttemptType(QuizAttemptType.CHAPTER_QUIZ);
        attempt.setScore(5);
        attempt.setTotalMarks(10);
        attempt.setStartedAt(OffsetDateTime.now());
        attempt.setCompletedAt(OffsetDateTime.now());
        attempt = quizAttemptRepository.save(attempt);

        QuizAnswer answer = new QuizAnswer();
        answer.setAttemptId(attempt.getAttemptId());
        answer.setQuestionId(q.getQuestionId());
        answer.setSelectedOptionId(incorrectOpt.getOptionId());
        answer.setIsCorrect(false);
        answer.setQuestionOrder(1);
        quizAnswerRepository.save(answer);
    }

    @Test
    @DisplayName("Mistake Explanation: Security and authorization rules")
    void testMistakeExplanationSecurity() throws Exception {
        // 1. Unauthenticated -> 401
        MistakeExplanationRequest req = new MistakeExplanationRequest(optionB.getOptionId());
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());

        // 2. Admin user -> 403 (STUDENT only)
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        // 3. Unverified student -> 403 (EMAIL_NOT_VERIFIED)
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, unverifiedToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        // 4. Student has NOT answered this question incorrectly -> 403 Forbidden
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Mistake Explanation: Successful generation, caching, and cache-hit behavior")
    void testMistakeExplanationSuccessAndCache() throws Exception {
        recordStudentIncorrectAnswer(student, question, optionB);

        MistakeExplanationRequest req = new MistakeExplanationRequest(optionB.getOptionId());

        // 1. First call -> Cache MISS, invokes AI, cached = false
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.explanation", notNullValue()))
                .andExpect(jsonPath("$.cached", is(false)))
                .andExpect(jsonPath("$.aiGenerated", is(true)))
                .andExpect(jsonPath("$.topic.name", is("Kinematics")))
                .andExpect(jsonPath("$.chapter.name", is("Mechanics")));

        assertTrue(aiExplanationCacheRepository.existsByQuestionIdAndSelectedOptionId(question.getQuestionId(), optionB.getOptionId()));

        // 2. Second call -> Cache HIT, returns cached immediately, cached = true
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.explanation", notNullValue()))
                .andExpect(jsonPath("$.cached", is(true)))
                .andExpect(jsonPath("$.aiGenerated", is(true)));
    }

    @Test
    @DisplayName("FR-QBANK-12: Cache invalidation on question/option edits")
    void testCacheInvalidationOnQuestionEdit() throws Exception {
        recordStudentIncorrectAnswer(student, question, optionB);

        // Seed cache
        AiExplanationCache cache = new AiExplanationCache(question.getQuestionId(), optionB.getOptionId(), "Cached explanation", "EN");
        aiExplanationCacheRepository.save(cache);
        assertTrue(aiExplanationCacheRepository.existsByQuestionIdAndSelectedOptionId(question.getQuestionId(), optionB.getOptionId()));

        // Non-content update (e.g., difficulty or topic) -> does NOT invalidate cache
        QuestionUpdateRequest nonContentReq = new QuestionUpdateRequest(
                topic.getTopicId(),
                question.getQuestionText(),
                question.getExplanation(),
                QuestionDifficulty.HARD,
                question.getLanguage(),
                List.of(
                        new QuestionOptionRequest(optionA.getOptionId(), optionA.getOptionText(), 1, true),
                        new QuestionOptionRequest(optionB.getOptionId(), optionB.getOptionText(), 2, false)
                )
        );
        questionService.updateQuestion(question.getQuestionId(), nonContentReq, admin.getUserId());
        assertTrue(aiExplanationCacheRepository.existsByQuestionIdAndSelectedOptionId(question.getQuestionId(), optionB.getOptionId()));

        // Content update: question text changed -> INVALIDATES cache
        QuestionUpdateRequest textChangeReq = new QuestionUpdateRequest(
                topic.getTopicId(),
                "Updated question text about gravity?",
                question.getExplanation(),
                QuestionDifficulty.HARD,
                question.getLanguage(),
                List.of(
                        new QuestionOptionRequest(optionA.getOptionId(), optionA.getOptionText(), 1, true),
                        new QuestionOptionRequest(optionB.getOptionId(), optionB.getOptionText(), 2, false)
                )
        );
        questionService.updateQuestion(question.getQuestionId(), textChangeReq, admin.getUserId());
        assertFalse(aiExplanationCacheRepository.existsByQuestionIdAndSelectedOptionId(question.getQuestionId(), optionB.getOptionId()));
    }

    @Test
    @DisplayName("Mistake Explanation: Graceful degradation when AI fails returns 503 AI_UNAVAILABLE")
    void testMistakeExplanationAiFailure() throws Exception {
        recordStudentIncorrectAnswer(student, question, optionB);
        mockAiProvider.setFailMode(true);

        MistakeExplanationRequest req = new MistakeExplanationRequest(optionB.getOptionId());
        mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                        .header(HttpHeaders.AUTHORIZATION, studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code", is("AI_UNAVAILABLE")));
    }

    @Test
    @DisplayName("Study Advice: Endpoint returns 204 when no advice exists, and 200 with validated items when present")
    void testStudyAdviceEndpoint() throws Exception {
        // 1. Unauthenticated -> 401
        mockMvc.perform(get("/api/me/study-advice"))
                .andExpect(status().isUnauthorized());

        // 2. Student with no advice yet -> 204 No Content
        mockMvc.perform(get("/api/me/study-advice")
                        .header(HttpHeaders.AUTHORIZATION, studentToken))
                .andExpect(status().isNoContent());

        // 3. Save advice entity
        String itemsJson = """
            [
              {
                "key": "QUIZ_1",
                "type": "TAKE_CHAPTER_QUIZ",
                "title": "Practice Vectors",
                "reason": "Strengthen your core concepts",
                "target": { "kind": "QUIZ", "chapterId": 1 }
              }
            ]
            """;
        StudentAiAdvice advice = new StudentAiAdvice(
                student.getUserId(),
                "Focus on regular chapter revisions and practicing weak areas.",
                itemsJson,
                OffsetDateTime.now()
        );
        studentAiAdviceRepository.save(advice);

        // 4. Student fetches advice -> 200 OK
        mockMvc.perform(get("/api/me/study-advice")
                        .header(HttpHeaders.AUTHORIZATION, studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adviceText", containsString("Focus on regular chapter revisions")))
                .andExpect(jsonPath("$.recommendedItems", hasSize(1)))
                .andExpect(jsonPath("$.recommendedItems[0].key", is("QUIZ_1")))
                .andExpect(jsonPath("$.recommendedItems[0].title", is("Practice Vectors")));

        // 5. Verify LearningOverviewResponse advice field is populated
        var overview = recommendationService.getOverview(student.getUserId());
        assertNotNull(overview.advice());
        assertEquals("Focus on regular chapter revisions and practicing weak areas.", overview.advice());
    }
}
