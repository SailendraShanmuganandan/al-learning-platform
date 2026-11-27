package com.allearning.backend.ai;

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
import com.allearning.backend.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level integration tests for AI safety controls:
 * 1. Global kill switch (app.ai.enabled=false) returns HTTP 503 with code AI_DISABLED.
 * 2. Student AI features disabled by default (app.ai.student-features-enabled=false).
 */
public class AiSafetyHttpIntegrationTest {

    @Nested
    @SpringBootTest
    @TestPropertySource(properties = {
            "spring.datasource.url=jdbc:h2:mem:aisafetykillswitchdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
            "spring.flyway.enabled=false",
            "app.ai.provider=mock",
            "app.ai.enabled=false",
            "app.ai.student-features-enabled=true"
    })
    class KillSwitchHttpTest {
        @Autowired private WebApplicationContext context;
        @Autowired private FilterChainProxy springSecurityFilterChain;
        @Autowired private UserRepository userRepository;
        @Autowired private PasswordEncoder passwordEncoder;
        @Autowired private JwtService jwtService;
        @Autowired private SubjectRepository subjectRepository;
        @Autowired private ChapterRepository chapterRepository;
        @Autowired private ChapterDocumentRepository documentRepository;
        @Autowired private QuizRepository quizRepository;
        @Autowired private QuestionRepository questionRepository;

        private MockMvc mockMvc;
        private String adminToken;
        private Chapter chapter;
        private ChapterDocument doc;
        private Question question;

        @BeforeEach
        void setUp() {
            mockMvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilter(springSecurityFilterChain)
                    .build();
            questionRepository.deleteAll();
            quizRepository.deleteAll();
            documentRepository.deleteAll();
            chapterRepository.deleteAll();
            subjectRepository.deleteAll();
            userRepository.deleteAll();

            User admin = new User("Admin KS", "admin-ks@example.com", passwordEncoder.encode("Pass123!"),
                    "0771234567", UserRole.ADMIN, AccountStatus.ACTIVE);
            admin.setEmailVerified(true);
            admin = userRepository.save(admin);
            adminToken = jwtService.generateToken(admin);

            Subject subject = subjectRepository.save(new Subject("Chemistry", "AL Chem"));
            chapter = chapterRepository.save(new Chapter(subject, "Bonding", 1, "Ionic/Covalent"));
            ChapterDocument d = new ChapterDocument(
                    chapter.getChapterId(), "Doc", "doc.pdf", "application/pdf", 512L,
                    "docs/" + UUID.randomUUID() + ".pdf", admin.getUserId(), false
            );
            d.setExtractionStatus(ExtractionStatus.EXTRACTED);
            d.setExtractedText("Sample chemistry content for generation.");
            doc = documentRepository.save(d);

            Quiz quiz = new Quiz(chapter.getChapterId(), "Bonding Quiz");
            quiz.setStatus(QuizStatus.PUBLISHED);
            quiz = quizRepository.save(quiz);

            Question q = new Question();
            q.setQuizId(quiz.getQuizId());
            q.setLanguage("EN");
            q.setQuestionText("Which bond shares electrons?");
            q.setDifficulty(QuestionDifficulty.EASY);
            q.setStatus(QuestionStatus.PENDING);
            q.setSource(QuestionSource.MANUAL);
            q.setCreatedBy(admin.getUserId());
            q.addOption(new QuestionOption("Covalent", 1, true));
            q.addOption(new QuestionOption("Ionic", 2, false));
            question = questionRepository.save(q);
        }

        @Test
        @DisplayName("Kill Switch (app.ai.enabled=false): AI endpoints return 503 with code AI_DISABLED")
        void killSwitch_returns503WithCodeAiDisabled() throws Exception {
            String body = String.format("""
                    {
                      "documentId": %d,
                      "requestedCount": 5,
                      "language": "EN"
                    }
                    """, doc.getId());

            mockMvc.perform(post("/api/admin/chapters/" + chapter.getChapterId() + "/question-generation-jobs")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code", is("AI_DISABLED")))
                    .andExpect(jsonPath("$.message", containsString("AI_ENABLED=false")));

            mockMvc.perform(post("/api/admin/questions/" + question.getQuestionId() + "/generate-explanation")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code", is("AI_DISABLED")))
                    .andExpect(jsonPath("$.message", containsString("AI_ENABLED=false")));
        }
    }

    @Nested
    @SpringBootTest
    @TestPropertySource(properties = {
            "spring.datasource.url=jdbc:h2:mem:aisafetystudentdefaultdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
            "spring.datasource.driver-class-name=org.h2.Driver",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
            "spring.flyway.enabled=false",
            "app.ai.provider=mock"
            // Intentionally do NOT set app.ai.student-features-enabled so default (false) is tested
    })
    class StudentFeaturesDisabledByDefaultTest {
        @Autowired private WebApplicationContext context;
        @Autowired private FilterChainProxy springSecurityFilterChain;
        @Autowired private UserRepository userRepository;
        @Autowired private PasswordEncoder passwordEncoder;
        @Autowired private JwtService jwtService;
        @Autowired private SubjectRepository subjectRepository;
        @Autowired private ChapterRepository chapterRepository;
        @Autowired private QuizRepository quizRepository;
        @Autowired private QuestionRepository questionRepository;

        private MockMvc mockMvc;
        private String studentToken;
        private Question question;

        @BeforeEach
        void setUp() {
            mockMvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilter(springSecurityFilterChain)
                    .build();
            questionRepository.deleteAll();
            quizRepository.deleteAll();
            chapterRepository.deleteAll();
            subjectRepository.deleteAll();
            userRepository.deleteAll();

            User student = new User("Student Default", "student-default-ai@example.com",
                    passwordEncoder.encode("Pass123!"), "0771234567", UserRole.STUDENT, AccountStatus.ACTIVE);
            student.setEmailVerified(true);
            student = userRepository.save(student);
            studentToken = jwtService.generateToken(student);

            Subject subject = subjectRepository.save(new Subject("Biology", "AL Bio"));
            Chapter chapter = chapterRepository.save(new Chapter(subject, "Cells", 1, "Cell biology"));
            Quiz quiz = new Quiz(chapter.getChapterId(), "Cells Quiz");
            quiz.setStatus(QuizStatus.PUBLISHED);
            quiz = quizRepository.save(quiz);

            Question q = new Question();
            q.setQuizId(quiz.getQuizId());
            q.setLanguage("EN");
            q.setQuestionText("What is a cell?");
            q.setDifficulty(QuestionDifficulty.EASY);
            q.setStatus(QuestionStatus.APPROVED);
            q.setSource(QuestionSource.MANUAL);
            q.setCreatedBy(student.getUserId());
            question = questionRepository.save(q);
        }

        @Test
        @DisplayName("Student AI features are disabled by default: mistake-explanation and study-advice are rejected")
        void studentFeaturesDisabledByDefault_rejectsRequests() throws Exception {
            int explainStatus = mockMvc.perform(post("/api/questions/" + question.getQuestionId() + "/mistake-explanation")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andReturn().getResponse().getStatus();
            assertNotEquals(200, explainStatus, "Mistake explanation must be disabled by default");

            int adviceStatus = mockMvc.perform(get("/api/me/study-advice")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                    .andReturn().getResponse().getStatus();
            assertNotEquals(200, adviceStatus, "Study advice must be disabled by default");
        }
    }
}
