package com.allearning.backend.learning.document;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.learning.document.dto.ChapterDocumentUpdateRequest;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.DocumentStatus;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import com.allearning.backend.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:chapterdoctestdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_UPPER=false",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "app.storage.type=local",
        "app.storage.documents-dir=target/test-uploads/documents",
        "app.storage.documents-max-size-mb=20"
})
public class AdminChapterDocumentControllerIntegrationTest {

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
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private MockMvc mockMvc;
    private String adminToken;
    private String studentToken;
    private Chapter testChapter;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        chapterDocumentRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();

        // 1. Create admin
        User admin = new User(
                "Doc Admin",
                "doc_admin@test.com",
                passwordEncoder.encode("AdminPass123!"),
                "0771112233",
                UserRole.ADMIN,
                AccountStatus.ACTIVE
        );
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);
        adminToken = jwtService.generateToken(admin);

        // 2. Create student
        User student = new User(
                "Doc Student",
                "doc_student@test.com",
                passwordEncoder.encode("StudentPass123!"),
                "0774445566",
                UserRole.STUDENT,
                AccountStatus.ACTIVE
        );
        student.setEmailVerified(true);
        student = userRepository.save(student);
        studentToken = jwtService.generateToken(student);

        // 3. Create Subject and Chapter
        Subject subject = new Subject("Physics", "A/L Physics curriculum");
        subject = subjectRepository.save(subject);

        testChapter = new Chapter(subject, "Mechanics", 1, "Newtonian mechanics");
        testChapter = chapterRepository.save(testChapter);
    }

    @AfterEach
    void tearDown() {
        chapterDocumentRepository.deleteAll();
        chapterRepository.deleteAll();
        subjectRepository.deleteAll();
        userRepository.deleteAll();
    }

    // =========================================================================
    // 1. Security Tests (401 Anonymous, 403 Student)
    // =========================================================================

    @Test
    void security_anonymousRequests_return401() throws Exception {
        mockMvc.perform(get("/api/admin/chapters/" + testChapter.getChapterId() + "/documents"))
                .andExpect(status().isUnauthorized());

        MockMultipartFile file = new MockMultipartFile(
                "file", "test.pdf", "application/pdf", DocumentTextExtractorTest.createTextPdf("Test content")
        );
        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents").file(file))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/admin/documents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest("New", null, null))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void security_studentRequests_return403() throws Exception {
        mockMvc.perform(get("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        MockMultipartFile file = new MockMultipartFile(
                "file", "test.pdf", "application/pdf", DocumentTextExtractorTest.createTextPdf("Test content")
        );
        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/documents/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest("New", null, null))))
                .andExpect(status().isForbidden());
    }

    // =========================================================================
    // 2. Upload Validation Tests
    // =========================================================================

    @Test
    void upload_unknownChapter_returns404() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "test.pdf", "application/pdf", DocumentTextExtractorTest.createTextPdf("Test text")
        );

        mockMvc.perform(multipart("/api/admin/chapters/999999/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void upload_emptyFile_returns400() throws Exception {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.pdf", "application/pdf", new byte[0]
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(emptyFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("cannot be empty")));
    }

    @Test
    void upload_extensionSpoofing_rejectsWith400() throws Exception {
        // Exe disguised with .pdf extension
        byte[] exeBytes = new byte[] { 0x4D, 0x5A, (byte) 0x90, 0x00, 0x03, 0x00 };
        MockMultipartFile spoofedFile = new MockMultipartFile(
                "file", "notes.pdf", "application/pdf", exeBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(spoofedFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Unsupported document content type")));
    }

    @Test
    void upload_plainTextDisguisedAsPdf_rejectsWith400() throws Exception {
        byte[] txtBytes = "This is a plain text file pretending to be a pdf".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile textFile = new MockMultipartFile(
                "file", "syllabus.pdf", "application/pdf", txtBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(textFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Unsupported document content type")));
    }

    @Test
    void upload_pathTraversalFilename_hasNoEffectOnStorageKey() throws Exception {
        byte[] pdfBytes = DocumentTextExtractorTest.createTextPdf("Safe content with malicious filename");
        MockMultipartFile file = new MockMultipartFile(
                "file", "../../hack.pdf", "application/pdf", pdfBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.originalFileName", equalTo("hack.pdf")));

        ChapterDocument saved = chapterDocumentRepository.findAll().get(0);
        assertFalse(saved.getStorageKey().contains(".."));
        assertFalse(saved.getStorageKey().contains("/"));
        assertTrue(saved.getStorageKey().startsWith("doc_"));
    }

    // =========================================================================
    // 3. Extraction Status Handling (EXTRACTED, NO_TEXT, FAILED)
    // =========================================================================

    @Test
    void upload_validPdf_returns201Extracted_andSavesRow() throws Exception {
        byte[] pdfBytes = DocumentTextExtractorTest.createTextPdf("Momentum and Conservation of Momentum Unit 2");
        MockMultipartFile file = new MockMultipartFile(
                "file", "momentum.pdf", "application/pdf", pdfBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .param("displayName", "Unit 2 Momentum")
                        .param("isChatbotSource", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName", equalTo("Unit 2 Momentum")))
                .andExpect(jsonPath("$.originalFileName", equalTo("momentum.pdf")))
                .andExpect(jsonPath("$.extractionStatus", equalTo("EXTRACTED")))
                .andExpect(jsonPath("$.isChatbotSource", equalTo(true)))
                .andExpect(jsonPath("$.status", equalTo("ACTIVE")))
                .andExpect(jsonPath("$.extractedText").doesNotExist())
                .andExpect(jsonPath("$.storageKey").doesNotExist());

        ChapterDocument saved = chapterDocumentRepository.findAll().get(0);
        assertEquals("Unit 2 Momentum", saved.getDisplayName());
        assertEquals(ExtractionStatus.EXTRACTED, saved.getExtractionStatus());
        assertTrue(saved.getExtractedText().contains("Conservation of Momentum"));
        assertTrue(saved.isChatbotSource());
    }

    @Test
    void upload_pdfWithNoText_returns201NoText_andRowIsSaved() throws Exception {
        byte[] emptyPdfBytes = DocumentTextExtractorTest.createEmptyPdf();
        MockMultipartFile file = new MockMultipartFile(
                "file", "scanned_doc.pdf", "application/pdf", emptyPdfBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .param("isChatbotSource", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus", equalTo("NO_TEXT")))
                .andExpect(jsonPath("$.extractionMessage", containsString("Scanned or image-only")))
                .andExpect(jsonPath("$.isChatbotSource", equalTo(false))) // Cannot be chatbot without extracted text
                .andExpect(jsonPath("$.status", equalTo("ACTIVE")));

        ChapterDocument saved = chapterDocumentRepository.findAll().get(0);
        assertEquals(ExtractionStatus.NO_TEXT, saved.getExtractionStatus());
        assertNull(saved.getExtractedText());
        assertFalse(saved.isChatbotSource());
    }

    @Test
    void upload_corruptedPdf_returns201Failed_andRowIsSaved() throws Exception {
        byte[] corruptBytes = new byte[] { '%', 'P', 'D', 'F', '-', '1', '.', '4', 0x01, 0x02, (byte) 0xFF };
        MockMultipartFile file = new MockMultipartFile(
                "file", "corrupt.pdf", "application/pdf", corruptBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.extractionStatus", equalTo("FAILED")))
                .andExpect(jsonPath("$.extractionMessage", notNullValue()))
                .andExpect(jsonPath("$.status", equalTo("ACTIVE")));

        ChapterDocument saved = chapterDocumentRepository.findAll().get(0);
        assertEquals(ExtractionStatus.FAILED, saved.getExtractionStatus());
        assertNotNull(saved.getExtractionMessage());
    }

    // =========================================================================
    // 4. List and Privacy Tests
    // =========================================================================

    @Test
    void listDocuments_neverIncludesExtractedTextOrStorageKey() throws Exception {
        byte[] pdfBytes = DocumentTextExtractorTest.createTextPdf("Sensitive internal text that must not be in list");
        MockMultipartFile file = new MockMultipartFile(
                "file", "notes.pdf", "application/pdf", pdfBytes
        );

        mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].displayName", equalTo("notes.pdf")))
                .andExpect(jsonPath("$[0].extractionStatus", equalTo("EXTRACTED")))
                .andExpect(jsonPath("$[0].extractedText").doesNotExist())
                .andExpect(jsonPath("$[0].storageKey").doesNotExist());
    }

    // =========================================================================
    // 5. PATCH Tests (Rename, Chatbot Flag, Soft Removal)
    // =========================================================================

    @Test
    void patchDocument_renameAndChatbotToggle_andSoftRemoval() throws Exception {
        // Upload a valid doc first
        byte[] pdfBytes = DocumentTextExtractorTest.createTextPdf("Kinematics Formulas and Definitions");
        MockMultipartFile file = new MockMultipartFile(
                "file", "kinematics.pdf", "application/pdf", pdfBytes
        );

        String responseJson = mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long docId = objectMapper.readTree(responseJson).get("id").asLong();

        // 1. Rename
        mockMvc.perform(patch("/api/admin/documents/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest("Kinematics Master Notes", null, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName", equalTo("Kinematics Master Notes")));

        // 2. Enable Chatbot source (valid because ACTIVE + EXTRACTED)
        mockMvc.perform(patch("/api/admin/documents/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest(null, true, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isChatbotSource", equalTo(true)));

        // 3. Soft remove
        mockMvc.perform(patch("/api/admin/documents/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest(null, null, DocumentStatus.REMOVED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", equalTo("REMOVED")))
                .andExpect(jsonPath("$.isChatbotSource", equalTo(false)));

        // Default list excludes removed
        mockMvc.perform(get("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // List with includeRemoved=true includes it
        mockMvc.perform(get("/api/admin/chapters/" + testChapter.getChapterId() + "/documents?includeRemoved=true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].status", equalTo("REMOVED")));

        // Modifying removed document is rejected
        mockMvc.perform(patch("/api/admin/documents/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest("Rename Attempt", null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Removed documents cannot be modified")));
    }

    @Test
    void patchDocument_chatbotFlagRejectedForNoTextDocument() throws Exception {
        byte[] emptyPdf = DocumentTextExtractorTest.createEmptyPdf();
        MockMultipartFile file = new MockMultipartFile(
                "file", "scan.pdf", "application/pdf", emptyPdf
        );

        String responseJson = mockMvc.perform(multipart("/api/admin/chapters/" + testChapter.getChapterId() + "/documents")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long docId = objectMapper.readTree(responseJson).get("id").asLong();

        // Attempting to set chatbot source on NO_TEXT doc -> 400
        mockMvc.perform(patch("/api/admin/documents/" + docId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChapterDocumentUpdateRequest(null, true, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("only ACTIVE documents with extraction status EXTRACTED")));
    }
}
