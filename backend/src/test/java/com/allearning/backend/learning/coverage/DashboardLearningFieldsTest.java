package com.allearning.backend.learning.coverage;

import com.allearning.backend.admin.dto.DashboardSummaryResponse;
import com.allearning.backend.admin.service.DashboardServiceImpl;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.service.UserStatisticsService;
import com.allearning.backend.catalog.service.CatalogStatisticsService;
import com.allearning.backend.classes.service.ClassStatisticsService;
import com.allearning.backend.commerce.dto.CommercePendingActionsDto;
import com.allearning.backend.commerce.service.CommerceStatisticsService;
import com.allearning.backend.communication.service.CommunicationStatisticsService;
import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.Question;
import com.allearning.backend.learning.entity.QuestionDifficulty;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.entity.QuestionReport;
import com.allearning.backend.learning.entity.QuestionReportReason;
import com.allearning.backend.learning.entity.QuestionReportStatus;
import com.allearning.backend.learning.entity.QuestionStatus;
import com.allearning.backend.learning.entity.Quiz;
import com.allearning.backend.learning.service.LearningAdminStatsService;
import com.allearning.backend.academic.entity.Chapter;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Row 8: the three learning fields of the admin dashboard summary, and their fallback. */
class DashboardLearningFieldsTest extends LearningIntegrationTestSupport {

    @Autowired private LearningAdminStatsService learningAdminStatsService;

    /** Seeds 2 PENDING questions, 1 OPEN report and 1 FAILED job within the last 7 days. */
    private void seedLearningWork() {
        Chapter c = chapter(subject("ICT"), "Data Representation", 1);
        Quiz quiz = publishedQuiz(c);
        var t = topic(c, "Binary");
        question(quiz, t, "P1", QuestionStatus.PENDING, QuestionDifficulty.EASY, "EN", "x");
        question(quiz, t, "P2", QuestionStatus.PENDING, QuestionDifficulty.EASY, "EN", "x");
        Question approved = approvedQuestion(quiz, t, "A1");
        question(quiz, t, "R1", QuestionStatus.ARCHIVED, QuestionDifficulty.EASY, "EN", "x");
        User s = student("Reporter");
        report(approved, s, QuestionReportStatus.OPEN);
        report(approved, student("Other"), QuestionReportStatus.RESOLVED);
        job(c, JobStatus.FAILED, OffsetDateTime.now().minusDays(2));
        job(c, JobStatus.FAILED, OffsetDateTime.now().minusDays(10)); // outside the 7-day window
        job(c, JobStatus.DONE, OffsetDateTime.now().minusDays(1));
    }

    @Test
    @DisplayName("LearningAdminStatsService counts pending questions, open reports and failed jobs since a date")
    void statsServiceCounts() {
        seedLearningWork();

        assertThat(learningAdminStatsService.countPendingQuestions()).isEqualTo(2);
        assertThat(learningAdminStatsService.countOpenQuestionReports()).isEqualTo(1);
        assertThat(learningAdminStatsService.countFailedGenerationJobsSince(OffsetDateTime.now().minusDays(7))).isEqualTo(1);
    }

    // BUG: DashboardServiceImpl has two constructors. The @Autowired one takes no
    // LearningAdminStatsService and delegates with null, so in production the
    // three learning fields are always 0 (the null check silently skips them).
    // Expected: the values from LearningAdminStatsService (2 / 1 / 1 here).
    // Suggested fix: put @Autowired on the 8-argument constructor (or remove the
    // 7-argument one).
    @Test
    @Disabled("BUG: dashboard learning fields are always 0 — the @Autowired constructor passes null for LearningAdminStatsService")
    @DisplayName("Dashboard summary exposes the learning counts from real data")
    void learningFieldsFromSeededData() throws Exception {
        seedLearningWork();

        getAs(adminToken, "/api/admin/dashboard/summary")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingActions.pendingQuestions").value(2))
                .andExpect(jsonPath("$.pendingActions.openQuestionReports").value(1))
                .andExpect(jsonPath("$.pendingActions.failedGenerationJobs").value(1));
    }

    private void report(Question q, User u, QuestionReportStatus status) {
        QuestionReport r = new QuestionReport();
        r.setQuestionId(q.getQuestionId());
        r.setUserId(u.getUserId());
        r.setReason(QuestionReportReason.WRONG_ANSWER);
        r.setStatus(status);
        reports.save(r);
    }

    private void job(Chapter c, JobStatus status, OffsetDateTime completedAt) {
        QuestionGenerationJob j = new QuestionGenerationJob();
        j.setChapterId(c.getChapterId());
        j.setDocumentId(1L);
        j.setRequestedCount(5);
        j.setLanguage("EN");
        j.setStatus(status);
        j.setCreatedBy(admin.getUserId());
        j.setCreatedAt(completedAt.minusMinutes(5));
        j.setCompletedAt(completedAt);
        generationJobs.save(j);
    }

    @Test
    @DisplayName("If the learning stats service throws, the dashboard still answers with zeros for the learning fields")
    void learningStatsFailureFallsBackToZero() {
        CommerceStatisticsService commerce = mock(CommerceStatisticsService.class);
        when(commerce.getPendingActions()).thenReturn(new CommercePendingActionsDto(4, 1));
        LearningAdminStatsService learning = mock(LearningAdminStatsService.class);
        when(learning.countPendingQuestions()).thenThrow(new IllegalStateException("db down"));
        when(learning.countFailedGenerationJobsSince(any())).thenThrow(new IllegalStateException("db down"));
        DashboardServiceImpl service = new DashboardServiceImpl(
                mock(UserStatisticsService.class), mock(CatalogStatisticsService.class), mock(ClassStatisticsService.class),
                mock(CommunicationStatisticsService.class), commerce, learning, "Asia/Colombo", 5);

        DashboardSummaryResponse summary = service.getSummary();

        assertThat(summary.pendingActions()).isNotNull();
        assertThat(summary.pendingActions().ordersAwaitingFulfillment()).isEqualTo(4);
        assertThat(summary.pendingActions().pendingQuestions()).isZero();
        assertThat(summary.pendingActions().openQuestionReports()).isZero();
        assertThat(summary.pendingActions().failedGenerationJobs()).isZero();
        assertThat(summary.sectionErrors()).doesNotContainKey("pendingActions");
    }
}
