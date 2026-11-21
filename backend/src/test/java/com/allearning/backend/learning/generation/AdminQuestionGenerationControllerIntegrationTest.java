package com.allearning.backend.learning.generation;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.entity.*;
import com.allearning.backend.learning.generation.dto.JobStartRequest;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:questiongentestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.storage.type=local",
        "app.storage.documents-dir=target/test-uploads/documents",
        "app.storage.documents-max-size-mb=20",
        "app.ai.provider=mock",
        "app.generation.max-questions-per-job=50",
        "app.generation.default-questions=20",
        "app.generation.options-per-question=4",
        "app.generation.scheduler-enabled=false"
})
public class AdminQuestionGenerationControllerIntegrationTest {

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
    private ChapterDocumentRepository chapterDocumentRepository;

    @Autowired
    private QuestionGenerationJobRepository jobRepository;

    @Autowired
    private QuizRepository quizRepository;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private ChapterTopicRepository topicRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private MockMvc mockMvc;
    private String adminToken;
    private String studentToken;
    private Long adminId;
    private Long testChapterId;
    private Long otherChapterId;
    private Long validDocId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        cleanDatabase();

        // 1. Create admin
        User admin = new User(
                "Gen Admin",
                "gen_admin@test.com",
                passwordEncoder.encode("AdminPass123!"),
                "0771112233",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);
        adminId = admin.getUserId();
        adminToken = jwtService.generateToken(admin);

        // 2. Create student
        User student = new User(
                "Gen Student",
                "gen_student@test.com",
                passwordEncoder.encode("StudentPass123!"),
                "0774445566",
                UserRole.STUDENT,
                AccountStatus.ACTIVE
        );
        student.setEmailVerified(true);
        student = userRepository.save(student);
        studentToken = jwtService.generateToken(student);

        // 3. Create Subject and Chapters
        Subject subject = new Subject("Combined Mathematics", "A/L Math syllabus");
        subject = subjectRepository.save(subject);

        Chapter testChapter = new Chapter(subject, "Trigonometry", 1, "Trigonometric functions");
        testChapter = chapterRepository.save(testChapter);
        testChapterId = testChapter.getChapterId();

        Chapter otherChapter = new Chapter(subject, "Algebra", 2, "Polynomials");
        otherChapter = chapterRepository.save(otherChapter);
        otherChapterId = otherChapter.getChapterId();

        // 4. Create an active, extracted chapter document using Long-id constructor
        ChapterDocument doc = new ChapterDocument(
                testChapterId,
                "Trigonometry Overview",
                "trig_overview.pdf",
                "application/pdf",
                1024L,
                "docs/test/" + UUID.randomUUID() + ".pdf",
                adminId,
                false
        );
        doc.setExtractionStatus(ExtractionStatus.EXTRACTED);
        doc.setExtractedText(
                "Trigonometric ratios are fundamental in geometry. The sine rule states that " +
                "a / sin(A) = b / sin(B) = c / sin(C). The cosine rule provides a relationship " +
                "between sides and cosine of an included angle: a^2 = b^2 + c^2 - 2bc cos(A). " +
                "These formulas apply to all plane triangles in Euclidean geometry."
        );
        doc = chapterDocumentRepository.save(doc);
        validDocId = doc.getId();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        questionRepository.deleteAll();
        jobRepository.deleteAll();
        quizRepository.deleteAll();
        chapterDocumentRepository.deleteAll();
        topicRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();
    }

    // =========================================================================
    // 1. Security Tests
    // =========================================================================

    @Test
    @DisplayName("Anonymous request to start job is rejected with 401")
    void testStartJobAnonymous() throws Exception {
        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Student request to start job is rejected with 403")
    void testStartJobStudentForbidden() throws Exception {
        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Anonymous request to list jobs is rejected with 401")
    void testListJobsAnonymous() throws Exception {
        mockMvc.perform(get("/api/admin/question-generation-jobs"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Anonymous request to get job by id is rejected with 401")
    void testGetJobAnonymous() throws Exception {
        mockMvc.perform(get("/api/admin/question-generation-jobs/1"))
                .andExpect(status().isUnauthorized());
    }

    // =========================================================================
    // 2. Start Job via JSON & Auto-Draft Quiz
    // =========================================================================

    @Test
    @DisplayName("Admin starts job with valid document: returns 202 Accepted and creates draft quiz if missing")
    void testStartJobSuccess() throws Exception {
        // No quiz should exist initially
        assertTrue(quizRepository.findByChapterId(testChapterId).isEmpty());

        JobStartRequest request = new JobStartRequest(validDocId, 10, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").isNumber())
                .andExpect(jsonPath("$.chapterId", is(testChapterId.intValue())))
                .andExpect(jsonPath("$.documentId", is(validDocId.intValue())))
                .andExpect(jsonPath("$.requestedCount", is(10)))
                .andExpect(jsonPath("$.language", is("EN")))
                .andExpect(jsonPath("$.status", anyOf(is("PENDING"), is("RUNNING"), is("DONE"))));

        // Draft quiz must have been created
        assertTrue(quizRepository.findByChapterId(testChapterId).isPresent());
        Quiz quiz = quizRepository.findByChapterId(testChapterId).get();
        assertEquals(QuizStatus.DRAFT, quiz.getStatus());
    }

    // =========================================================================
    // 3. 409 Conflict: Only one PENDING/RUNNING job per chapter
    // =========================================================================

    @Test
    @DisplayName("Returns 409 Conflict if a PENDING job already exists for chapter")
    void testActiveJobConflictPending() throws Exception {
        // Seed an existing PENDING job
        QuestionGenerationJob existingJob = new QuestionGenerationJob();
        existingJob.setChapterId(testChapterId);
        existingJob.setDocumentId(validDocId);
        existingJob.setRequestedCount(20);
        existingJob.setLanguage("EN");
        existingJob.setStatus(JobStatus.PENDING);
        existingJob.setCreatedBy(adminId);
        jobRepository.save(existingJob);

        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Returns 409 Conflict if a RUNNING job already exists for chapter")
    void testActiveJobConflictRunning() throws Exception {
        QuestionGenerationJob runningJob = new QuestionGenerationJob();
        runningJob.setChapterId(testChapterId);
        runningJob.setDocumentId(validDocId);
        runningJob.setRequestedCount(20);
        runningJob.setLanguage("EN");
        runningJob.setStatus(JobStatus.RUNNING);
        runningJob.setCreatedBy(adminId);
        runningJob.setStartedAt(OffsetDateTime.now());
        jobRepository.save(runningJob);

        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    // =========================================================================
    // 4. Validation Errors
    // =========================================================================

    @Test
    @DisplayName("Rejects questionCount > 50 with 400 Bad Request")
    void testRejectsExceedingQuestionCount() throws Exception {
        JobStartRequest request = new JobStartRequest(validDocId, 51, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Rejects unsupported language with 400 Bad Request")
    void testRejectsUnsupportedLanguage() throws Exception {
        JobStartRequest request = new JobStartRequest(validDocId, 20, "FR");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Rejects document belonging to a different chapter with 400 Bad Request")
    void testRejectsDocumentFromDifferentChapter() throws Exception {
        // validDocId belongs to testChapterId, but we submit for otherChapterId
        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + otherChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Rejects document with extraction status FAILED with 400 Bad Request")
    void testRejectsUnextractedDocument() throws Exception {
        ChapterDocument failedDoc = new ChapterDocument(
                testChapterId,
                "Corrupted File",
                "corrupted.pdf",
                "application/pdf",
                500L,
                "docs/test/corrupted.pdf",
                adminId,
                false
        );
        failedDoc.setExtractionStatus(ExtractionStatus.FAILED);
        failedDoc = chapterDocumentRepository.save(failedDoc);

        JobStartRequest request = new JobStartRequest(failedDoc.getId(), 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Returns 404 when chapter does not exist")
    void testNonExistentChapter() throws Exception {
        JobStartRequest request = new JobStartRequest(validDocId, 20, "EN");

        mockMvc.perform(post("/api/admin/chapters/999999/question-generation-jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    // =========================================================================
    // 5. External File Upload (Multipart)
    // =========================================================================

    @Test
    @DisplayName("Rejects file with invalid content (plain text posing as PDF) with 400")
    void testStartJobWithInvalidFileContent() throws Exception {
        MockMultipartFile fakePdf = new MockMultipartFile(
                "file",
                "fake.pdf",
                "application/pdf",
                "This is actually plain text, not a valid PDF file.".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapterId + "/question-generation-jobs")
                        .file(fakePdf)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .param("questionCount", "20")
                        .param("language", "EN"))
                .andExpect(status().isBadRequest());
    }

    // =========================================================================
    // 6. Read Endpoints: Get by ID & List with filtering
    // =========================================================================

    @Test
    @DisplayName("GET /api/admin/question-generation-jobs/{id} returns job details")
    void testGetJobById() throws Exception {
        QuestionGenerationJob job = new QuestionGenerationJob();
        job.setChapterId(testChapterId);
        job.setDocumentId(validDocId);
        job.setRequestedCount(20);
        job.setGeneratedCount(15);
        job.setLanguage("EN");
        job.setStatus(JobStatus.DONE);
        job.setCreatedBy(adminId);
        job.setStartedAt(OffsetDateTime.now().minusMinutes(2));
        job.setCompletedAt(OffsetDateTime.now());
        job = jobRepository.save(job);

        mockMvc.perform(get("/api/admin/question-generation-jobs/" + job.getJobId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId", is(job.getJobId().intValue())))
                .andExpect(jsonPath("$.chapterId", is(testChapterId.intValue())))
                .andExpect(jsonPath("$.requestedCount", is(20)))
                .andExpect(jsonPath("$.generatedCount", is(15)))
                .andExpect(jsonPath("$.status", is("DONE")));
    }

    @Test
    @DisplayName("GET /api/admin/question-generation-jobs/999 returns 404 for missing job")
    void testGetJobByIdNotFound() throws Exception {
        mockMvc.perform(get("/api/admin/question-generation-jobs/999999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /api/admin/question-generation-jobs lists jobs filtered by chapter")
    void testListJobsFiltered() throws Exception {
        QuestionGenerationJob job1 = new QuestionGenerationJob();
        job1.setChapterId(testChapterId);
        job1.setDocumentId(validDocId);
        job1.setRequestedCount(10);
        job1.setLanguage("EN");
        job1.setStatus(JobStatus.DONE);
        job1.setCreatedBy(adminId);
        jobRepository.save(job1);

        // Job for otherChapter — should NOT appear in filtered results
        QuestionGenerationJob job2 = new QuestionGenerationJob();
        job2.setChapterId(otherChapterId);
        job2.setDocumentId(validDocId);
        job2.setRequestedCount(5);
        job2.setLanguage("EN");
        job2.setStatus(JobStatus.FAILED);
        job2.setCreatedBy(adminId);
        jobRepository.save(job2);

        mockMvc.perform(get("/api/admin/question-generation-jobs")
                        .param("chapterId", testChapterId.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].chapterId", is(testChapterId.intValue())));
    }
}
