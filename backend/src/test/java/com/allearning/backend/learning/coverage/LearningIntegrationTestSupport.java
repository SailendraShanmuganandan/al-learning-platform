package com.allearning.backend.learning.coverage;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.ai.repository.AiUsageLogRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.entity.AssessmentScopeType;
import com.allearning.backend.learning.entity.AssessmentStatus;
import com.allearning.backend.learning.entity.AssessmentType;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.DiagnosticAssessment;
import com.allearning.backend.learning.entity.DiagnosticAssessmentAnswer;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.entity.QuestionOption;
import com.allearning.backend.learning.entity.QuestionSource;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.entity.QuizAnswer;
import com.allearning.backend.learning.entity.QuizAttempt;
import com.allearning.backend.learning.entity.QuizAttemptType;
import com.allearning.backend.learning.entity.QuizStatus;
import com.allearning.backend.learning.entity.TopicStatus;
import com.allearning.backend.learning.repository.AiExplanationCacheRepository;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import com.allearning.backend.learning.repository.ChapterTopicRepository;
import com.allearning.backend.learning.repository.DiagnosticAssessmentAnswerRepository;
import com.allearning.backend.learning.repository.DiagnosticAssessmentRepository;
import com.allearning.backend.learning.repository.MistakeRecordRepository;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import com.allearning.backend.learning.repository.QuestionOptionRepository;
import com.allearning.backend.learning.repository.QuestionReportRepository;
import com.allearning.backend.learning.repository.QuestionRepository;
import com.allearning.backend.learning.repository.QuizAnswerRepository;
import com.allearning.backend.learning.repository.QuizAttemptRepository;
import com.allearning.backend.learning.repository.QuizRepository;
import com.allearning.backend.learning.repository.StudentAiAdviceRepository;
import com.allearning.backend.learning.repository.StudySessionItemRepository;
import com.allearning.backend.learning.repository.StudySessionRepository;
import com.allearning.backend.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Shared base for the learning-engine integration tests.
 *
 * <p>All subclasses share ONE Spring context (identical annotations/properties),
 * backed by an in-memory H2 database in PostgreSQL mode, like the existing
 * learning tests. Learning properties are left at their production defaults
 * (thresholds 0.50/0.80, window 20, min answers 5, min eligible questions 5,
 * 10 questions per chapter attempt, report threshold 3) so tests exercise the
 * real configuration. Every test starts from an empty database.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:learningcoveragedb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        // Background schedulers must not race the tests; they call scheduled methods directly.
        "app.learning.study-session-cleanup-interval=86400000",
        "app.generation.cleanup-cron=-",
        "app.ai.provider=mock",
        "app.ai.min-interval-ms=0",
        "app.ai.global-daily-call-cap=0"
})
public abstract class LearningIntegrationTestSupport {

    protected static final String CORRECT = "Correct answer";

    @Autowired protected WebApplicationContext context;
    @Autowired protected FilterChainProxy securityFilter;
    @Autowired protected JwtService jwtService;
    @Autowired protected UserRepository users;
    @Autowired protected SubjectRepository subjects;
    @Autowired protected ChapterRepository chapters;
    @Autowired protected ChapterTopicRepository topics;
    @Autowired protected QuizRepository quizzes;
    @Autowired protected QuestionRepository questions;
    @Autowired protected QuestionOptionRepository questionOptions;
    @Autowired protected QuizAttemptRepository attempts;
    @Autowired protected QuizAnswerRepository answers;
    @Autowired protected DiagnosticAssessmentRepository assessments;
    @Autowired protected DiagnosticAssessmentAnswerRepository assessmentAnswers;
    @Autowired protected MistakeRecordRepository mistakes;
    @Autowired protected QuestionReportRepository reports;
    @Autowired protected StudySessionRepository studySessions;
    @Autowired protected StudySessionItemRepository studySessionItems;
    @Autowired protected StudentAiAdviceRepository studentAiAdvice;
    @Autowired protected AiExplanationCacheRepository aiExplanationCache;
    @Autowired protected QuestionGenerationJobRepository generationJobs;
    @Autowired protected ChapterDocumentRepository chapterDocuments;
    @Autowired protected AiUsageLogRepository aiUsageLogs;

    protected MockMvc mvc;
    protected final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    protected User admin;
    protected String adminToken;

    private final AtomicInteger seq = new AtomicInteger();

    @BeforeEach
    void resetDatabaseAndMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilter(securityFilter).build();
        assessmentAnswers.deleteAll();
        assessments.deleteAll();
        studySessionItems.deleteAll();
        studySessions.deleteAll();
        answers.deleteAll();
        attempts.deleteAll();
        mistakes.deleteAll();
        reports.deleteAll();
        aiExplanationCache.deleteAll();
        studentAiAdvice.deleteAll();
        questionOptions.deleteAll();
        questions.deleteAll();
        generationJobs.deleteAll();
        chapterDocuments.deleteAll();
        quizzes.deleteAll();
        topics.deleteAll();
        chapters.deleteAll();
        subjects.deleteAll();
        aiUsageLogs.deleteAll();
        users.deleteAll();

        admin = user("Admin", UserRole.ADMIN, true);
        adminToken = jwtService.generateToken(admin);
    }

    // ---------------------------------------------------------------- users

    protected User user(String name, UserRole role, boolean emailVerified) {
        int n = seq.incrementAndGet();
        User u = users.save(new User(name, "user" + n + "@coverage.test", "hash", "+9477" + String.format("%07d", n), role, AccountStatus.ACTIVE));
        u.setEmailVerified(emailVerified);
        return users.save(u);
    }

    protected User student(String name) { return user(name, UserRole.STUDENT, true); }

    protected User unverifiedStudent(String name) { return user(name, UserRole.STUDENT, false); }

    protected String token(User u) { return jwtService.generateToken(u); }

    protected static String bearer(String token) { return "Bearer " + token; }

    // -------------------------------------------------------------- content

    protected Subject subject(String name) {
        return subjects.save(new Subject(name, name + " subject"));
    }

    protected Chapter chapter(Subject subject, String name, int order) {
        return chapters.save(new Chapter(subject, name, order, null));
    }

    protected ChapterTopic topic(Chapter chapter, String name) {
        ChapterTopic t = new ChapterTopic(chapter.getChapterId(), name);
        t.setStatus(TopicStatus.ACTIVE);
        return topics.save(t);
    }

    protected Quiz publishedQuiz(Chapter chapter) {
        Quiz q = new Quiz(chapter.getChapterId(), chapter.getName() + " Quiz");
        q.setStatus(QuizStatus.PUBLISHED);
        return quizzes.save(q);
    }

    /** An approved, eligible question with three options; option 1 is correct. */
    protected Question approvedQuestion(Quiz quiz, ChapterTopic topic, String text) {
        return question(quiz, topic, text, QuestionStatus.APPROVED, QuestionDifficulty.EASY, "EN", "Because " + text);
    }

    protected Question question(Quiz quiz, ChapterTopic topic, String text, QuestionStatus status,
                                QuestionDifficulty difficulty, String language, String explanation) {
        Question q = new Question();
        q.setQuizId(quiz.getQuizId());
        q.setTopicId(topic != null ? topic.getTopicId() : null);
        q.setQuestionText(text);
        q.setExplanation(explanation);
        q.setSourceExcerpt("Source excerpt for " + text);
        q.setDifficulty(difficulty);
        q.setLanguage(language);
        q.setStatus(status);
        q.setSource(QuestionSource.MANUAL);
        q.setCreatedBy(admin.getUserId());
        if (status == QuestionStatus.APPROVED) {
            q.setApprovedBy(admin.getUserId());
            q.setApprovedAt(OffsetDateTime.now());
        }
        q = questions.save(q);
        q.addOption(new QuestionOption(CORRECT, 1, true));
        q.addOption(new QuestionOption("Wrong answer A", 2, false));
        q.addOption(new QuestionOption("Wrong answer B", 3, false));
        return questions.save(q);
    }

    protected List<Question> approvedQuestions(Quiz quiz, ChapterTopic topic, int count, String prefix) {
        List<Question> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) list.add(approvedQuestion(quiz, topic, prefix + " " + i));
        return list;
    }

    protected Long correctOptionId(Long questionId) {
        return questionOptions.findAll().stream()
                .filter(o -> o.getQuestion().getQuestionId().equals(questionId) && o.isCorrect())
                .findFirst().orElseThrow().getOptionId();
    }

    protected Long wrongOptionId(Long questionId) {
        return questionOptions.findAll().stream()
                .filter(o -> o.getQuestion().getQuestionId().equals(questionId) && !o.isCorrect())
                .findFirst().orElseThrow().getOptionId();
    }

    // ------------------------------------------------- graded answer history

    /**
     * Stores a COMPLETED chapter-quiz attempt with the given correctness per
     * question (cycled if there are more results than questions).
     */
    protected QuizAttempt completedAttempt(User student, Quiz quiz, List<Question> qs, List<Boolean> correct,
                                           OffsetDateTime completedAt) {
        QuizAttempt a = new QuizAttempt();
        a.setUserId(student.getUserId());
        a.setAttemptType(QuizAttemptType.CHAPTER_QUIZ);
        a.setQuizId(quiz.getQuizId());
        a.setTotalMarks(correct.size());
        a.setScore((int) correct.stream().filter(Boolean::booleanValue).count());
        a.setStartedAt(completedAt.minusMinutes(10));
        a.setCompletedAt(completedAt);
        a = attempts.save(a);
        for (int i = 0; i < correct.size(); i++) {
            Question q = qs.get(i % qs.size());
            QuizAnswer ans = new QuizAnswer();
            ans.setAttemptId(a.getAttemptId());
            ans.setQuestionId(q.getQuestionId());
            ans.setQuestionOrder(i + 1);
            ans.setIsCorrect(correct.get(i));
            ans.setSelectedOptionId(correct.get(i) ? correctOptionId(q.getQuestionId()) : wrongOptionId(q.getQuestionId()));
            answers.save(ans);
        }
        return a;
    }

    /** {@code correctCount} correct answers followed by wrong ones, {@code total} in all. */
    protected static List<Boolean> results(int correctCount, int total) {
        List<Boolean> r = new ArrayList<>();
        for (int i = 0; i < total; i++) r.add(i < correctCount);
        return r;
    }

    protected DiagnosticAssessment completedDiagnostic(User student, List<Question> qs, List<Boolean> correct,
                                                       OffsetDateTime completedAt) {
        DiagnosticAssessment d = new DiagnosticAssessment();
        d.setUserId(student.getUserId());
        d.setAssessmentType(AssessmentType.INITIAL_DIAGNOSTIC);
        d.setScopeType(AssessmentScopeType.ALL_SUBJECTS);
        d.setStatus(AssessmentStatus.COMPLETED);
        d.setTotalMarks(correct.size());
        d.setScore((int) correct.stream().filter(Boolean::booleanValue).count());
        d.setStartedAt(completedAt.minusMinutes(20));
        d.setCompletedAt(completedAt);
        d = assessments.save(d);
        for (int i = 0; i < correct.size(); i++) {
            Question q = qs.get(i % qs.size());
            DiagnosticAssessmentAnswer ans = new DiagnosticAssessmentAnswer();
            ans.setAssessmentId(d.getAssessmentId());
            ans.setQuestionId(q.getQuestionId());
            ans.setQuestionOrder(i + 1);
            ans.setIsCorrect(correct.get(i));
            ans.setSelectedOptionId(correct.get(i) ? correctOptionId(q.getQuestionId()) : wrongOptionId(q.getQuestionId()));
            assessmentAnswers.save(ans);
        }
        return d;
    }

    // ----------------------------------------------------------------- HTTP

    protected ResultActions getAs(String token, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", bearer(token)));
    }

    protected ResultActions postAs(String token, String url, Object body) throws Exception {
        return mvc.perform(post(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String s ? s : mapper.writeValueAsString(body)));
    }

    protected ResultActions patchAs(String token, String url, Object body) throws Exception {
        return mvc.perform(patch(url).header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String s ? s : mapper.writeValueAsString(body)));
    }

    protected JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    protected JsonNode json(ResultActions actions) throws Exception {
        return json(actions.andReturn());
    }

    /**
     * Submits an in-progress attempt, answering each question correctly or
     * not according to {@code correct} (by question order), using option ids
     * looked up from the database (the response may order options differently).
     */
    protected JsonNode submitAttempt(String token, long attemptId, List<Boolean> correct) throws Exception {
        JsonNode attempt = json(getAs(token, "/api/quiz-attempts/" + attemptId));
        List<java.util.Map<String, Object>> payload = new ArrayList<>();
        JsonNode qs = attempt.get("questions");
        for (int i = 0; i < qs.size(); i++) {
            long qId = qs.get(i).get("questionId").asLong();
            boolean ok = correct.get(Math.min(i, correct.size() - 1));
            payload.add(java.util.Map.of("questionId", qId, "selectedOptionId", ok ? correctOptionId(qId) : wrongOptionId(qId)));
        }
        return json(postAs(token, "/api/quiz-attempts/" + attemptId + "/submit", java.util.Map.of("answers", payload)));
    }
}
