package com.allearning.backend.ai;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.ai.provider.MockAiProvider;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.repository.*;
import com.allearning.backend.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.OffsetDateTime;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * FR-AI-06 Graceful Degradation Regression Test.
 * <p>
 * Verifies that when the AI provider experiences total failure / outage (mock failure mode),
 * the core assessment workflows (quiz starting, answering, submitting, scoring, and results)
 * remain 100% operational without regression or downtime.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:airegressiontestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.learning.attempt-question-count=2",
        "app.learning.min-eligible-questions=2",
        "app.ai.provider=mock",
        "app.ai.mock.fail=true" // Failure mode enabled!
})
public class AiRegressionTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired private SubjectRepository subjects;
    @Autowired private ChapterRepository chapters;
    @Autowired private ChapterTopicRepository topics;
    @Autowired private QuizRepository quizzes;
    @Autowired private QuestionRepository questions;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private MockAiProvider mockAiProvider;

    private MockMvc mvc;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    private User admin;
    private User student;
    private String studentToken;
    private Quiz quiz;
    private Question question1;
    private Question question2;
    private QuestionOption q1CorrectOpt;
    private QuestionOption q2CorrectOpt;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilter(springSecurityFilterChain).build();
        mockAiProvider.setFailMode(true); // Explicitly ensure AI failure mode is active

        admin = users.save(new User("Admin User", "admin@airegression.com", "hash", "+94771111111", UserRole.ADMIN, AccountStatus.ACTIVE));
        admin.setEmailVerified(true);
        admin = users.save(admin);

        student = users.save(new User("AI Student", "student@airegression.com", "hash", "+94772222222", UserRole.STUDENT, AccountStatus.ACTIVE));
        student.setEmailVerified(true);
        student = users.save(student);
        studentToken = jwt.generateToken(student);

        Subject subject = subjects.save(new Subject("ICT", "Information Technology"));
        Chapter chapter = chapters.save(new Chapter(subject, "Networking", 1, null));

        ChapterTopic topic = new ChapterTopic(chapter.getChapterId(), "OSI Model");
        topic.setStatus(TopicStatus.ACTIVE);
        topic = topics.save(topic);

        quiz = new Quiz(chapter.getChapterId(), "Networking Quiz");
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz = quizzes.save(quiz);

        // Q1
        question1 = new Question();
        question1.setQuizId(quiz.getQuizId());
        question1.setQuestionText("What is IP in networking?");
        question1.setExplanation("IP stands for Internet Protocol");
        question1.setTopicId(topic.getTopicId());
        question1.setDifficulty(QuestionDifficulty.EASY);
        question1.setLanguage("EN");
        question1.setStatus(QuestionStatus.APPROVED);
        question1.setSource(QuestionSource.MANUAL);
        question1.setCreatedBy(admin.getUserId());
        question1.setApprovedBy(admin.getUserId());
        question1.setApprovedAt(OffsetDateTime.now());
        question1 = questions.save(question1);

        q1CorrectOpt = new QuestionOption("Internet Protocol", 1, true);
        question1.addOption(q1CorrectOpt);
        question1.addOption(new QuestionOption("Internal Port", 2, false));
        question1 = questions.save(question1);

        // Q2
        question2 = new Question();
        question2.setQuizId(quiz.getQuizId());
        question2.setQuestionText("What is TCP in networking?");
        question2.setExplanation("TCP stands for Transmission Control Protocol");
        question2.setTopicId(topic.getTopicId());
        question2.setDifficulty(QuestionDifficulty.EASY);
        question2.setLanguage("EN");
        question2.setStatus(QuestionStatus.APPROVED);
        question2.setSource(QuestionSource.MANUAL);
        question2.setCreatedBy(admin.getUserId());
        question2.setApprovedBy(admin.getUserId());
        question2.setApprovedAt(OffsetDateTime.now());
        question2 = questions.save(question2);

        q2CorrectOpt = new QuestionOption("Transmission Control Protocol", 1, true);
        question2.addOption(q2CorrectOpt);
        question2.addOption(new QuestionOption("Total Communication Port", 2, false));
        question2 = questions.save(question2);
    }

    @AfterEach
    void tearDown() {
        mockAiProvider.setFailMode(false);
    }

    @Test
    @DisplayName("FR-AI-06: Quiz start, answering, submitting, scoring and results succeed during AI provider outage")
    void quizWorkflowOperatesNormallyDuringAiOutage() throws Exception {
        // 1. Verify AI provider is indeed failing
        assertTrue(mockAiProvider.isFailMode());

        // 2. Start quiz attempt
        MvcResult startResult = mvc.perform(post("/api/quizzes/" + quiz.getQuizId() + "/attempts")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"EN\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("IN_PROGRESS")))
                .andReturn();

        long attemptId = mapper.readTree(startResult.getResponse().getContentAsString()).get("attemptId").asLong();

        Long opt1Id = question1.getOptions().stream().filter(QuestionOption::isCorrect).findFirst().orElseThrow().getOptionId();
        Long opt2Id = question2.getOptions().stream().filter(QuestionOption::isCorrect).findFirst().orElseThrow().getOptionId();

        // 3. Submit quiz answers
        String submitJson = "{\"answers\":[" +
                "{\"questionId\":" + question1.getQuestionId() + ",\"selectedOptionId\":" + opt1Id + "}," +
                "{\"questionId\":" + question2.getQuestionId() + ",\"selectedOptionId\":" + opt2Id + "}" +
                "]}";
        mvc.perform(post("/api/quiz-attempts/" + attemptId + "/submit")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("COMPLETED")))
                .andExpect(jsonPath("$.score", is(2)))
                .andExpect(jsonPath("$.totalMarks", is(2)))
                .andExpect(jsonPath("$.percentage", is(100.0)));

        // 4. Retrieve quiz attempt results
        mvc.perform(get("/api/quiz-attempts/" + attemptId)
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attemptId", is((int) attemptId)))
                .andExpect(jsonPath("$.status", is("COMPLETED")))
                .andExpect(jsonPath("$.score", is(2)));
    }
}
