package com.allearning.backend.learning;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.dto.BulkQuestionActionRequest;
import com.allearning.backend.learning.dto.QuestionPatchRequest;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.repository.*;
import com.allearning.backend.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;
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
        "spring.datasource.url=jdbc:h2:mem:questionreviewtestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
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
        "app.learning.low-correct-rate-percent=40",
        "app.learning.low-correct-rate-min-answers=10"
})
public class AdminQuestionReviewIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private FilterChainProxy springSecurityFilterChain;
    @Autowired private UserRepository userRepository;
    @Autowired private SubjectRepository subjectRepository;
    @Autowired private ChapterRepository chapterRepository;
    @Autowired private ChapterTopicRepository topicRepository;
    @Autowired private QuizRepository quizRepository;
    @Autowired private QuestionRepository questionRepository;
    @Autowired private QuestionOptionRepository questionOptionRepository;
    @Autowired private ChapterDocumentRepository chapterDocumentRepository;
    @Autowired private QuestionGenerationJobRepository jobRepository;
    @Autowired private QuestionReportRepository questionReportRepository;
    @Autowired private QuizAnswerRepository quizAnswerRepository;
    @Autowired private QuizAttemptRepository quizAttemptRepository;
    @Autowired private DiagnosticAssessmentAnswerRepository diagnosticAnswerRepository;
    @Autowired private JwtService jwtService;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private MockMvc mockMvc;
    private String adminToken;
    private String studentToken;
    private Long adminId;
    private Long studentId;
    private Long testChapterId;
    private Long otherChapterId;
    private Long testQuizId;
    private Long activeTopicId;
    private Long inactiveTopicId;
    private Long otherChapterTopicId;
    private Long activeDocId;
    private Long removedDocId;
    private Long testJobId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        cleanDatabase();

        // 1. Create admin user
        User admin = new User(
                "Review Admin",
                "review_admin@test.com",
                passwordEncoder.encode("AdminPass123!"),
                "0771112233",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);
        adminId = admin.getUserId();
        adminToken = jwtService.generateToken(admin);

        // 2. Create student user
        User student = new User(
                "Review Student",
                "review_student@test.com",
                passwordEncoder.encode("StudentPass123!"),
                "0774445566",
                UserRole.STUDENT,
                AccountStatus.ACTIVE
        );
        student.setEmailVerified(true);
        student = userRepository.save(student);
        studentId = student.getUserId();
        studentToken = jwtService.generateToken(student);

        // 3. Create Subject and Chapters
        Subject subject = new Subject("Combined Mathematics", "A/L Math syllabus");
        subject = subjectRepository.save(subject);

        Chapter testChapter = new Chapter(subject, "Differential Calculus", 1, "Limits and Derivatives");
        testChapter = chapterRepository.save(testChapter);
        testChapterId = testChapter.getChapterId();

        Chapter otherChapter = new Chapter(subject, "Integral Calculus", 2, "Integration");
        otherChapter = chapterRepository.save(otherChapter);
        otherChapterId = otherChapter.getChapterId();

        // 4. Create Quiz for testChapter
        Quiz quiz = new Quiz(testChapterId, "Differential Calculus Quiz");
        quiz.setStatus(QuizStatus.PUBLISHED);
        quiz = quizRepository.save(quiz);
        testQuizId = quiz.getQuizId();

        // 5. Create Topics
        ChapterTopic activeTopic = new ChapterTopic(testChapterId, "Chain Rule");
        activeTopic = topicRepository.save(activeTopic);
        activeTopicId = activeTopic.getTopicId();

        ChapterTopic inactiveTopic = new ChapterTopic(testChapterId, "Obsolete Limits");
        inactiveTopic.setStatus(TopicStatus.INACTIVE);
        inactiveTopic = topicRepository.save(inactiveTopic);
        inactiveTopicId = inactiveTopic.getTopicId();

        ChapterTopic otherTopic = new ChapterTopic(otherChapterId, "Riemann Sums");
        otherTopic = topicRepository.save(otherTopic);
        otherChapterTopicId = otherTopic.getTopicId();

        // 6. Create Documents (Active and Removed)
        ChapterDocument docActive = new ChapterDocument(
                testChapterId,
                "Calculus Notes",
                "calc_notes.pdf",
                "application/pdf",
                2048L,
                "docs/test/" + UUID.randomUUID() + ".pdf",
                adminId,
                false
        );
        docActive.setExtractionStatus(ExtractionStatus.EXTRACTED);
        docActive = chapterDocumentRepository.save(docActive);
        activeDocId = docActive.getId();

        ChapterDocument docRemoved = new ChapterDocument(
                testChapterId,
                "Old Syllabus Doc",
                "old_syllabus.pdf",
                "application/pdf",
                1024L,
                "docs/test/" + UUID.randomUUID() + ".pdf",
                adminId,
                false
        );
        docRemoved.setStatus(DocumentStatus.REMOVED);
        docRemoved = chapterDocumentRepository.save(docRemoved);
        removedDocId = docRemoved.getId();

        // 7. Create Generation Job
        QuestionGenerationJob job = new QuestionGenerationJob();
        job.setChapterId(testChapterId);
        job.setDocumentId(activeDocId);
        job.setRequestedCount(10);
        job.setGeneratedCount(10);
        job.setRejectedCount(0);
        job.setLanguage("EN");
        job.setStatus(JobStatus.DONE);
        job.setCreatedBy(adminId);
        job = jobRepository.save(job);
        testJobId = job.getJobId();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        quizAnswerRepository.deleteAll();
        quizAttemptRepository.deleteAll();
        diagnosticAnswerRepository.deleteAll();
        questionReportRepository.deleteAll();
        questionOptionRepository.deleteAll();
        questionRepository.deleteAll();
        jobRepository.deleteAll();
        quizRepository.deleteAll();
        chapterDocumentRepository.deleteAll();
        topicRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();
    }

    private Question createQuestion(
            Long quizId,
            Long topicId,
            String text,
            QuestionStatus status,
            QuestionSource source,
            QuestionDifficulty difficulty,
            String language,
            Long docId,
            Long jobId,
            String excerpt,
            Long createdBy
    ) {
        Question q = new Question();
        q.setQuizId(quizId);
        q.setTopicId(topicId);
        q.setQuestionText(text);
        q.setExplanation("Explanation for " + text);
        q.setStatus(status);
        q.setSource(source);
        q.setDifficulty(difficulty);
        q.setLanguage(language);
        q.setSourceDocumentId(docId);
        q.setGenerationJobId(jobId);
        q.setSourceExcerpt(excerpt);
        q.setCreatedBy(createdBy);
        q.setCreatedAt(OffsetDateTime.now());
        q.setUpdatedAt(OffsetDateTime.now());
        if (status == QuestionStatus.APPROVED) {
            q.setApprovedBy(createdBy);
            q.setApprovedAt(OffsetDateTime.now());
        }
        return questionRepository.save(q);
    }

    private void addOptions(Question q, int count, int correctIndex) {
        for (int i = 1; i <= count; i++) {
            QuestionOption opt = new QuestionOption("Option " + i, i, (i == correctIndex));
            opt.setQuestion(q);
            questionOptionRepository.save(opt);
        }
    }

    @Test
    @DisplayName("Step 1: List questions with comprehensive filters and rich response structure")
    void testListQuestionsWithFiltersAndRichDetails() throws Exception {
        // Q1: PENDING, AI, Active Topic, HARD, EN, docActive, testJobId
        Question q1 = createQuestion(testQuizId, activeTopicId, "Find derivative of sin(x^2)",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.HARD, "EN",
                activeDocId, testJobId, "d/dx sin(u) = cos(u)*u'", adminId);
        addOptions(q1, 4, 1);

        // Q2: APPROVED, MANUAL, Active Topic, EASY, SI, docActive, null job
        Question q2 = createQuestion(testQuizId, activeTopicId, "Basic derivative of x^2",
                QuestionStatus.APPROVED, QuestionSource.MANUAL, QuestionDifficulty.EASY, "SI",
                activeDocId, null, null, adminId);
        addOptions(q2, 3, 2);

        // Q3: ARCHIVED, AI, Inactive Topic, MEDIUM, EN, docRemoved, null job
        Question q3 = createQuestion(testQuizId, inactiveTopicId, "Obsolete limit question",
                QuestionStatus.ARCHIVED, QuestionSource.AI, QuestionDifficulty.MEDIUM, "EN",
                removedDocId, null, null, adminId);
        addOptions(q3, 2, 1);

        // Q4: PENDING, MANUAL, Active Topic, with OPEN QuestionReport
        Question q4 = createQuestion(testQuizId, activeTopicId, "Reported question with typo",
                QuestionStatus.PENDING, QuestionSource.MANUAL, QuestionDifficulty.MEDIUM, "EN",
                null, null, null, adminId);
        addOptions(q4, 4, 1);
        QuestionReport report = new QuestionReport();
        report.setQuestionId(q4.getQuestionId());
        report.setUserId(studentId);
        report.setReason(QuestionReportReason.UNCLEAR);
        report.setComment("Typo in question");
        report.setStatus(QuestionReportStatus.OPEN);
        questionReportRepository.save(report);

        // Q5: APPROVED, MANUAL, Active Topic, with low correct rate (10 answers, 2 correct = 20%)
        Question q5 = createQuestion(testQuizId, activeTopicId, "Tricky calculus question",
                QuestionStatus.APPROVED, QuestionSource.MANUAL, QuestionDifficulty.HARD, "EN",
                null, null, null, adminId);
        addOptions(q5, 4, 1);
        QuizAttempt attempt = new QuizAttempt();
        attempt.setUserId(studentId);
        attempt.setAttemptType(QuizAttemptType.CHAPTER_QUIZ);
        attempt.setQuizId(testQuizId);
        attempt.setStartedAt(OffsetDateTime.now());
        attempt.setCompletedAt(OffsetDateTime.now());
        attempt = quizAttemptRepository.save(attempt);

        for (int i = 0; i < 10; i++) {
            QuizAnswer ans = new QuizAnswer();
            ans.setAttemptId(attempt.getAttemptId());
            ans.setQuestionId(q5.getQuestionId());
            ans.setQuestionOrder(1);
            ans.setIsCorrect(i < 2); // 2 correct, 8 incorrect = 20%
            quizAnswerRepository.save(ans);
        }

        // Test 1: All questions in chapter
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(5)));

        // Test 2: Filter status=PENDING
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].questionId", containsInAnyOrder(q1.getQuestionId().intValue(), q4.getQuestionId().intValue())));

        // Test 3: Filter source=AI
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("source", "AI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].questionId", containsInAnyOrder(q1.getQuestionId().intValue(), q3.getQuestionId().intValue())));

        // Test 4: Filter difficulty=HARD
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("difficulty", "HARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].questionId", containsInAnyOrder(q1.getQuestionId().intValue(), q5.getQuestionId().intValue())));

        // Test 5: Filter language=SI
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("language", "SI"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(q2.getQuestionId()));

        // Test 6: Filter sourceDocumentId=activeDocId
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("sourceDocumentId", String.valueOf(activeDocId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[*].questionId", containsInAnyOrder(q1.getQuestionId().intValue(), q2.getQuestionId().intValue())));

        // Test 7: Filter generationJobId=testJobId
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("generationJobId", String.valueOf(testJobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(q1.getQuestionId()));

        // Test 8: Filter reported=true
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("reported", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(q4.getQuestionId()))
                .andExpect(jsonPath("$.content[0].openReportCount").value(1));

        // Test 9: Filter lowCorrectRate=true
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("lowCorrectRate", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(q5.getQuestionId()))
                .andExpect(jsonPath("$.content[0].answerCount").value(10))
                .andExpect(jsonPath("$.content[0].correctRate").value(20.0))
                .andExpect(jsonPath("$.content[0].hasRecordedAnswers").value(true));

        // Test 10: Filter sourceDocumentRemoved=true
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("sourceDocumentRemoved", "true"))
                .andDo(org.springframework.test.web.servlet.result.MockMvcResultHandlers.print())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].questionId").value(q3.getQuestionId()))
                .andExpect(jsonPath("$.content[0].sourceDocumentRemoved").value(true));

        // Test 11: Verify rich structure on Q1
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("generationJobId", String.valueOf(testJobId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sourceExcerpt").value("d/dx sin(u) = cos(u)*u'"))
                .andExpect(jsonPath("$.content[0].explanation").value("Explanation for Find derivative of sin(x^2)"))
                .andExpect(jsonPath("$.content[0].sourceDocument.displayName").value("Calculus Notes"))
                .andExpect(jsonPath("$.content[0].sourceDocument.status").value("ACTIVE"))
                .andExpect(jsonPath("$.content[0].options", hasSize(4)))
                .andExpect(jsonPath("$.content[0].options[0].isCorrect").value(true))
                .andExpect(jsonPath("$.content[0].options[1].isCorrect").value(false))
                .andExpect(jsonPath("$.content[0].createdByName").value("Review Admin"));
    }

    @Test
    @DisplayName("Step 2: Bulk approve validates each question atomically with precise skip reasons")
    void testBulkApproveValidationAndAtomicExecution() throws Exception {
        // 1. Valid question: active topic, 4 options, 1 correct
        Question validQ = createQuestion(testQuizId, activeTopicId, "Valid Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(validQ, 4, 1);

        // 2. Inactive topic question
        Question inactiveTopicQ = createQuestion(testQuizId, inactiveTopicId, "Inactive Topic Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(inactiveTopicQ, 4, 1);

        // 3. Question with fewer than 2 options (1 option)
        Question oneOptionQ = createQuestion(testQuizId, activeTopicId, "One Option Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(oneOptionQ, 1, 1);

        // 4. Question with missing correct option (0 correct)
        Question noCorrectQ = createQuestion(testQuizId, activeTopicId, "No Correct Option Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(noCorrectQ, 4, 0); // correctIndex 0 -> none correct

        // 5. Question with blank text
        Question blankTextQ = createQuestion(testQuizId, activeTopicId, "   ",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(blankTextQ, 4, 1);

        // 6. Question already approved
        Question alreadyApprovedQ = createQuestion(testQuizId, activeTopicId, "Already Approved Question",
                QuestionStatus.APPROVED, QuestionSource.MANUAL, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(alreadyApprovedQ, 4, 1);

        // 7. Question archived
        Question archivedQ = createQuestion(testQuizId, activeTopicId, "Archived Question",
                QuestionStatus.ARCHIVED, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(archivedQ, 4, 1);

        // 8. Unknown ID: 999999L
        Long unknownId = 999999L;

        List<Long> idsToApprove = List.of(
                validQ.getQuestionId(),
                inactiveTopicQ.getQuestionId(),
                oneOptionQ.getQuestionId(),
                noCorrectQ.getQuestionId(),
                blankTextQ.getQuestionId(),
                alreadyApprovedQ.getQuestionId(),
                archivedQ.getQuestionId(),
                unknownId
        );

        BulkQuestionActionRequest req = new BulkQuestionActionRequest(idsToApprove);

        MvcResult result = mockMvc.perform(post("/api/admin/questions/bulk-approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());

        // Approved list contains validQ
        assertEquals(1, root.get("approved").size());
        assertEquals(validQ.getQuestionId(), root.get("approved").get(0).asLong());

        // Skipped list has 7 entries with exact reasons
        JsonNode skipped = root.get("skipped");
        assertEquals(7, skipped.size());

        // Helper to check skip reason
        java.util.Map<Long, String> skipMap = new java.util.HashMap<>();
        for (JsonNode item : skipped) {
            skipMap.put(item.get("id").asLong(), item.get("reason").asText());
        }

        assertEquals("inactive topic", skipMap.get(inactiveTopicQ.getQuestionId()));
        assertEquals("fewer than 2 options", skipMap.get(oneOptionQ.getQuestionId()));
        assertEquals("missing correct option", skipMap.get(noCorrectQ.getQuestionId()));
        assertEquals("blank text", skipMap.get(blankTextQ.getQuestionId()));
        assertEquals("already approved", skipMap.get(alreadyApprovedQ.getQuestionId()));
        assertEquals("archived question must be restored first", skipMap.get(archivedQ.getQuestionId()));
        assertEquals("not found", skipMap.get(unknownId));

        // Verify that validQ in database was updated with approved_by and approved_at
        Question reloaded = questionRepository.findById(validQ.getQuestionId()).orElseThrow();
        assertEquals(QuestionStatus.APPROVED, reloaded.getStatus());
        assertEquals(adminId, reloaded.getApprovedBy());
        assertNotNull(reloaded.getApprovedAt());
    }

    @Test
    @DisplayName("Bulk actions reject payloads exceeding 200 question IDs")
    void testBulkActionsMaxLimit() throws Exception {
        List<Long> largeList = new ArrayList<>();
        for (long i = 1; i <= 201; i++) {
            largeList.add(i);
        }

        BulkQuestionActionRequest req = new BulkQuestionActionRequest(largeList);

        // Bulk approve > 200 -> 400
        mockMvc.perform(post("/api/admin/questions/bulk-approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());

        // Bulk archive > 200 -> 400
        mockMvc.perform(post("/api/admin/questions/bulk-archive")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Step 3: Bulk archive questions clears approval metadata and retains answer records")
    void testBulkArchiveQuestions() throws Exception {
        // Q1: APPROVED with answer
        Question q1 = createQuestion(testQuizId, activeTopicId, "Approved to Archive",
                QuestionStatus.APPROVED, QuestionSource.MANUAL, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(q1, 4, 1);
        QuizAnswer ans = new QuizAnswer();
        ans.setAttemptId(200L);
        ans.setQuestionId(q1.getQuestionId());
        ans.setQuestionOrder(1);
        ans.setIsCorrect(true);
        quizAnswerRepository.save(ans);

        // Q2: PENDING
        Question q2 = createQuestion(testQuizId, activeTopicId, "Pending to Archive",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.MEDIUM, "EN", null, null, null, adminId);
        addOptions(q2, 4, 1);

        // Q3: Already ARCHIVED
        Question q3 = createQuestion(testQuizId, activeTopicId, "Already Archived",
                QuestionStatus.ARCHIVED, QuestionSource.AI, QuestionDifficulty.HARD, "EN", null, null, null, adminId);
        addOptions(q3, 4, 1);

        BulkQuestionActionRequest req = new BulkQuestionActionRequest(List.of(
                q1.getQuestionId(),
                q2.getQuestionId(),
                q3.getQuestionId(),
                888888L
        ));

        MvcResult result = mockMvc.perform(post("/api/admin/questions/bulk-archive")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(2, root.get("archived").size());
        assertEquals(2, root.get("skipped").size());

        // Verify Q1 metadata cleared
        Question reloadedQ1 = questionRepository.findById(q1.getQuestionId()).orElseThrow();
        assertEquals(QuestionStatus.ARCHIVED, reloadedQ1.getStatus());
        assertNull(reloadedQ1.getApprovedBy());
        assertNull(reloadedQ1.getApprovedAt());

        // Verify answer record is intact
        assertTrue(quizAnswerRepository.existsByQuestionId(q1.getQuestionId()));
    }

    @Test
    @DisplayName("Step 4: Restore question moves ARCHIVED -> PENDING, fails on PENDING/APPROVED")
    void testRestoreQuestion() throws Exception {
        Question archivedQ = createQuestion(testQuizId, activeTopicId, "Archived Q",
                QuestionStatus.ARCHIVED, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(archivedQ, 4, 1);

        Question pendingQ = createQuestion(testQuizId, activeTopicId, "Pending Q",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(pendingQ, 4, 1);

        Question approvedQ = createQuestion(testQuizId, activeTopicId, "Approved Q",
                QuestionStatus.APPROVED, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(approvedQ, 4, 1);

        // Restore ARCHIVED -> 200 OK
        mockMvc.perform(post("/api/admin/questions/" + archivedQ.getQuestionId() + "/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.approvedBy").doesNotExist());

        // Verify in DB
        Question reloaded = questionRepository.findById(archivedQ.getQuestionId()).orElseThrow();
        assertEquals(QuestionStatus.PENDING, reloaded.getStatus());
        assertNull(reloaded.getApprovedBy());
        assertNull(reloaded.getApprovedAt());

        // Restore PENDING -> 400 Bad Request
        mockMvc.perform(post("/api/admin/questions/" + pendingQ.getQuestionId() + "/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Only ARCHIVED questions can be restored")));

        // Restore APPROVED -> 400 Bad Request
        mockMvc.perform(post("/api/admin/questions/" + approvedQ.getQuestionId() + "/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Only ARCHIVED questions can be restored")));
    }

    @Test
    @DisplayName("Step 5: PATCH question updates topic and difficulty with validation and BR-38 checks")
    void testPatchQuestion() throws Exception {
        Question q = createQuestion(testQuizId, activeTopicId, "Question to patch",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(q, 4, 1);

        // 1. Valid patch: change difficulty to HARD
        QuestionPatchRequest patchDiff = new QuestionPatchRequest(null, QuestionDifficulty.HARD);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchDiff)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficulty").value("HARD"));

        // 2. Patch with inactive topic on approved question -> 400 Bad Request
        q.setStatus(QuestionStatus.APPROVED);
        q = questionRepository.save(q);

        QuestionPatchRequest patchInactiveTopic = new QuestionPatchRequest(inactiveTopicId, null);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchInactiveTopic)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Assigned topic is INACTIVE")));

        // 3. Patch with topic from other chapter -> 400 Bad Request
        QuestionPatchRequest patchOtherChapterTopic = new QuestionPatchRequest(otherChapterTopicId, null);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchOtherChapterTopic)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("does not belong to chapter")));

        // 4. Updating topic on answered question within same chapter succeeds (BR-38 allows topic/difficulty edits, forbids option changes)
        QuizAttempt patchAttempt = new QuizAttempt();
        patchAttempt.setUserId(studentId);
        patchAttempt.setAttemptType(QuizAttemptType.CHAPTER_QUIZ);
        patchAttempt.setQuizId(testQuizId);
        patchAttempt.setStartedAt(OffsetDateTime.now());
        patchAttempt.setCompletedAt(OffsetDateTime.now());
        patchAttempt = quizAttemptRepository.save(patchAttempt);

        QuizAnswer answer = new QuizAnswer();
        answer.setAttemptId(patchAttempt.getAttemptId());
        answer.setQuestionId(q.getQuestionId());
        answer.setQuestionOrder(1);
        answer.setIsCorrect(true);
        quizAnswerRepository.save(answer);

        ChapterTopic newActiveTopic = new ChapterTopic(testChapterId, "Product Rule");
        newActiveTopic = topicRepository.save(newActiveTopic);

        QuestionPatchRequest patchTopicWithAnswers = new QuestionPatchRequest(newActiveTopic.getTopicId(), null);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchTopicWithAnswers)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topicId").value(newActiveTopic.getTopicId()));

        // Changing difficulty alone on answered question is permitted
        QuestionPatchRequest patchDiffWithAnswers = new QuestionPatchRequest(null, QuestionDifficulty.MEDIUM);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchDiffWithAnswers)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.difficulty").value("MEDIUM"));
    }

    @Test
    @DisplayName("Single approve and archive endpoints succeed")
    void testSingleApproveAndArchive() throws Exception {
        Question q = createQuestion(testQuizId, activeTopicId, "Single Action Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(q, 4, 1);

        // Approve single
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvedByName").value("Review Admin"));

        // Archive single
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    @Test
    @DisplayName("Security checks: 401 unauthenticated, 403 student on all admin endpoints")
    void testSecurityChecks() throws Exception {
        Question q = createQuestion(testQuizId, activeTopicId, "Security Test Question",
                QuestionStatus.PENDING, QuestionSource.AI, QuestionDifficulty.EASY, "EN", null, null, null, adminId);
        addOptions(q, 4, 1);

        // 1. GET questions list
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/chapters/" + testChapterId + "/questions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 2. Single approve
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/approve"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 3. Single archive
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/archive"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/archive")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 4. Restore
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/restore"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/questions/" + q.getQuestionId() + "/restore")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 5. Bulk approve
        BulkQuestionActionRequest bulkReq = new BulkQuestionActionRequest(List.of(q.getQuestionId()));
        mockMvc.perform(post("/api/admin/questions/bulk-approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bulkReq)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/questions/bulk-approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bulkReq)))
                .andExpect(status().isForbidden());

        // 6. Bulk archive
        mockMvc.perform(post("/api/admin/questions/bulk-archive")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bulkReq)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/questions/bulk-archive")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bulkReq)))
                .andExpect(status().isForbidden());

        // 7. PATCH question
        QuestionPatchRequest patchReq = new QuestionPatchRequest(null, QuestionDifficulty.HARD);
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchReq)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch("/api/admin/questions/" + q.getQuestionId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchReq)))
                .andExpect(status().isForbidden());
    }
}
