package com.allearning.backend.security;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dynamic authorization sweep over EVERY /api/admin/** endpoint discovered via
 * Spring's RequestMappingHandlerMapping, plus cross-student isolation tests
 * for study sessions and mistakes.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:adminauthsweeptestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.learning.attempt-question-count=2",
        "app.learning.min-eligible-questions=2"
})
public class AdminAuthorizationSweepTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private ChapterRepository chapterRepository;
    @Autowired private ChapterTopicRepository topicRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionOptionRepository optionRepository;
    @Autowired private MistakeRecordRepository mistakeRecordRepository;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;
    private User studentA;
    private User studentB;
    private String studentAToken;
    private String studentBToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();
        objectMapper = new ObjectMapper().findAndRegisterModules();

        mistakeRecordRepository.deleteAll();
        optionRepository.deleteAll();
        questionRepository.deleteAll();
        quizRepository.deleteAll();
        topicRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();

        studentA = new User("Student A", "studenta-sweep@example.com", passwordEncoder.encode("Pass123!"),
                "0771111111", UserRole.STUDENT, AccountStatus.ACTIVE);
        studentA.setEmailVerified(true);
        studentA = userRepository.save(studentA);
        studentAToken = jwtService.generateToken(studentA);

        studentB = new User("Student B", "studentb-sweep@example.com", passwordEncoder.encode("Pass123!"),
                "0772222222", UserRole.STUDENT, AccountStatus.ACTIVE);
        studentB.setEmailVerified(true);
        studentB = userRepository.save(studentB);
        studentBToken = jwtService.generateToken(studentB);
    }

    @Test
    @DisplayName("Every /api/admin/** route returns 401 without token and 403 with STUDENT token")
    void allAdminRoutes_anonymousGets401_andStudentGets403() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> mappings = handlerMapping.getHandlerMethods();
        List<String> checkedRoutes = new ArrayList<>();

        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.entrySet()) {
            RequestMappingInfo info = entry.getKey();
            Set<String> patterns = info.getPatternValues();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            if (methods.isEmpty()) {
                methods = Set.of(RequestMethod.GET);
            }

            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/admin/")) {
                    continue;
                }
                String concretePath = pattern.replaceAll("\\{[^}]+\\}", "1");

                for (RequestMethod method : methods) {
                    HttpMethod httpMethod = HttpMethod.valueOf(method.name());
                    checkedRoutes.add(method.name() + " " + concretePath);

                    MockHttpServletRequestBuilder anonReq = request(httpMethod, concretePath);
                    int anonStatus = mockMvc.perform(anonReq)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    assertEquals(401, anonStatus,
                            "Expected 401 for anonymous " + method + " " + pattern + " (" + concretePath + ")");

                    MockHttpServletRequestBuilder studentReq = request(httpMethod, concretePath)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentAToken);
                    int studentStatus = mockMvc.perform(studentReq)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                    assertEquals(403, studentStatus,
                            "Expected 403 for STUDENT " + method + " " + pattern + " (" + concretePath + ")");
                }
            }
        }

        assertFalse(checkedRoutes.isEmpty(), "Should have discovered /api/admin/** routes");
        assertTrue(checkedRoutes.size() >= 20,
                "Expected broad /api/admin/** route coverage, found only: " + checkedRoutes.size());
    }

    @Test
    @DisplayName("Student B cannot access or abandon Student A's study session, and cannot see Student A's mistakes")
    void crossStudentIsolation_studySessionsAndMistakesAreIsolated() throws Exception {
        Subject subject = subjectRepository.save(new Subject("Physics", "AL Physics"));
        Chapter chapter = chapterRepository.save(new Chapter(subject, "Mechanics", 1, "Kinematics"));
        ChapterTopic topic = new ChapterTopic(chapter.getChapterId(), "Kinematics");
        topic.setStatus(TopicStatus.ACTIVE);
        topic = topicRepository.save(topic);
        Quiz quiz = new Quiz(chapter.getChapterId(), "Mechanics Quiz");
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz = quizRepository.save(quiz);

        List<Question> createdQuestions = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            Question q = new Question();
            q.setQuizId(quiz.getQuizId());
            q.setTopicId(topic.getTopicId());
            q.setLanguage("EN");
            q.setQuestionText("Q" + i);
            q.setDifficulty(QuestionDifficulty.EASY);
            q.setStatus(QuestionStatus.APPROVED);
            q.setSource(QuestionSource.MANUAL);
            q.setCreatedBy(studentA.getUserId());
            q = questionRepository.save(q);

            QuestionOption o1 = new QuestionOption("Correct", 1, true);
            o1.setQuestion(q);
            QuestionOption o2 = new QuestionOption("Wrong", 2, false);
            o2.setQuestion(q);
            optionRepository.saveAll(List.of(o1, o2));
            createdQuestions.add(q);
        }

        // Student A creates a study session
        MvcResult createRes = mockMvc.perform(post("/api/me/study-sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\":10,\"subjectId\":" + subject.getSubjectId()
                                + ",\"chapterId\":" + chapter.getChapterId() + ",\"language\":\"EN\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long sessionId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("sessionId").asLong();

        // Student B cannot view or abandon Student A's study session (403 or 404)
        int getOtherSessionStatus = mockMvc.perform(get("/api/me/study-sessions/" + sessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentBToken))
                .andReturn().getResponse().getStatus();
        assertTrue(getOtherSessionStatus == 403 || getOtherSessionStatus == 404,
                "Expected 403 or 404 when Student B fetches Student A's session, got " + getOtherSessionStatus);

        int abandonOtherSessionStatus = mockMvc.perform(post("/api/me/study-sessions/" + sessionId + "/abandon")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentBToken))
                .andReturn().getResponse().getStatus();
        assertTrue(abandonOtherSessionStatus == 403 || abandonOtherSessionStatus == 404,
                "Expected 403 or 404 when Student B abandons Student A's session, got " + abandonOtherSessionStatus);

        // Record a mistake for Student A only
        MistakeRecord mistake = new MistakeRecord(studentA.getUserId(), createdQuestions.get(0).getQuestionId());
        mistakeRecordRepository.save(mistake);

        // Student B's mistakes list must be empty (0 items)
        MvcResult mistakesRes = mockMvc.perform(get("/api/me/mistakes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentBToken))
                .andExpect(status().isOk())
                .andReturn();
        var mistakesNode = objectMapper.readTree(mistakesRes.getResponse().getContentAsString());
        assertEquals(0, mistakesNode.get("totalElements").asInt(),
                "Student B must not see Student A's mistakes");
    }
}
