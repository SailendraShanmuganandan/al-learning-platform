package com.allearning.backend.learning.service;

import com.allearning.backend.learning.dto.ChapterPerformanceDto;
import com.allearning.backend.learning.dto.LearningResourceInfo;
import com.allearning.backend.learning.dto.MistakeSummaryResponse;
import com.allearning.backend.learning.dto.Recommendation;
import com.allearning.backend.learning.dto.RecommendationType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Row 2: every branch of the rule-based recommendation strategy, ordering and tie-breaks. */
class RuleBasedRecommendationStrategyTest {

    private final RuleBasedRecommendationStrategy strategy = new RuleBasedRecommendationStrategy();

    /** Mutable builder for RecommendationContext with the production thresholds (0.40, 3). */
    private static final class Ctx {
        boolean verified = true;
        boolean offerDiagnostic = false;
        final List<ChapterPerformanceDto> perf = new ArrayList<>();
        final Map<Long, List<String>> weakTopics = new HashMap<>();
        long practiceableMistakes = 0;
        final Map<Long, Integer> mistakesByChapter = new HashMap<>();
        final Map<Long, List<LearningResourceInfo>> resources = new HashMap<>();
        final Map<Long, Long> quizzes = new HashMap<>();
        final Map<Long, OffsetDateTime> lastAnswer = new HashMap<>();
        final List<RecommendationContext.ChapterOrderInfo> syllabus = new ArrayList<>();

        Ctx chapter(long id, boolean participates, Long quizId) {
            syllabus.add(new RecommendationContext.ChapterOrderInfo(id, "Chapter " + id, (int) id, 1L, "ICT", participates));
            if (quizId != null) quizzes.put(id, quizId);
            return this;
        }

        Ctx perf(long id, double accuracy, PerformanceLevel level) {
            perf.add(new ChapterPerformanceDto(id, "Chapter " + id, 1L, "ICT", true, 20, accuracy, level, PerformanceTrend.STEADY));
            return this;
        }

        Ctx resource(long chapterId, long productId, String type, boolean owned) {
            resources.computeIfAbsent(chapterId, k -> new ArrayList<>())
                    .add(new LearningResourceInfo(productId, "Product " + productId, "product-" + productId, type, chapterId, owned));
            return this;
        }

        RecommendationContext build() {
            MistakeSummaryResponse summary = new MistakeSummaryResponse(practiceableMistakes, practiceableMistakes, 0, List.of());
            return new RecommendationContext(7L, verified, offerDiagnostic, offerDiagnostic ? "NO_ASSESSMENT" : null,
                    perf, weakTopics, summary, mistakesByChapter, resources, quizzes, lastAnswer, syllabus, 0.40, 3);
        }
    }

    @Nested
    @DisplayName("New student with no evaluated data")
    class NoData {
        @Test
        void offersTheDiagnosticFirst() {
            Ctx c = new Ctx().chapter(1, true, 11L);
            c.offerDiagnostic = true;

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.type()).isEqualTo(RecommendationType.TAKE_DIAGNOSTIC);
            assertThat(r.reasonCode()).isEqualTo("NO_DATA_DIAGNOSTIC");
            assertThat(r.alternatives()).isEmpty();
        }

        @Test
        void otherwiseExploresTheFirstParticipatingChapterWithAQuiz() {
            Ctx c = new Ctx().chapter(1, false, null).chapter(2, true, null).chapter(3, true, 33L);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.type()).isEqualTo(RecommendationType.EXPLORE_CHAPTER);
            assertThat(r.reasonCode()).isEqualTo("NO_DATA_EXPLORE_QUIZ");
            assertThat(r.target().chapterId()).isEqualTo(3L);
            assertThat(r.target().quizId()).isEqualTo(33L);
        }

        @Test
        void fallsBackToTheFirstChapterWhenNoQuizExists() {
            Recommendation r = strategy.recommend(new Ctx().chapter(4, true, null).chapter(5, true, null).build());

            assertThat(r.reasonCode()).isEqualTo("NO_DATA_EXPLORE_CHAPTER");
            assertThat(r.target().kind()).isEqualTo("CHAPTER");
            assertThat(r.target().chapterId()).isEqualTo(4L);
        }

        @Test
        void pointsToSubjectsWhenThereIsNoContent() {
            Recommendation r = strategy.recommend(new Ctx().build());

            assertThat(r.reasonCode()).isEqualTo("NO_DATA_SUBJECT_LIST");
            assertThat(r.target().kind()).isEqualTo("SUBJECT_LIST");
        }

        @Test
        void insufficientDataAloneStillCountsAsNoData() {
            Recommendation r = strategy.recommend(new Ctx().chapter(1, true, 11L).perf(1, 0.2, PerformanceLevel.INSUFFICIENT_DATA).build());

            assertThat(r.reasonCode()).isEqualTo("NO_DATA_EXPLORE_QUIZ");
        }
    }

    @Nested
    @DisplayName("Weak chapter rules")
    class Weak {
        @Test
        void veryWeakAccuracyWithAResourceReviewsTheResource() {
            Ctx c = new Ctx().chapter(1, true, 11L).perf(1, 0.30, PerformanceLevel.WEAK).resource(1, 100, "PHYSICAL_NOTE", false);
            c.mistakesByChapter.put(1L, 5);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.type()).isEqualTo(RecommendationType.REVIEW_RESOURCE);
            assertThat(r.reasonCode()).isEqualTo("WEAK_REVIEW_RESOURCE");
            assertThat(r.target().productId()).isEqualTo(100L);
        }

        @Test
        void accuracyExactlyAtTheVeryWeakThresholdIsNotVeryWeak() {
            Ctx c = new Ctx().chapter(1, true, 11L).perf(1, 0.40, PerformanceLevel.WEAK).resource(1, 100, "PHYSICAL_NOTE", false);
            c.mistakesByChapter.put(1L, 3);

            assertThat(strategy.recommend(c.build()).reasonCode()).isEqualTo("WEAK_PRACTICE_MISTAKES");
        }

        @Test
        void enoughMistakesSuggestMistakePractice() {
            Ctx c = new Ctx().chapter(1, true, 11L).perf(1, 0.45, PerformanceLevel.WEAK);
            c.mistakesByChapter.put(1L, 3);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.type()).isEqualTo(RecommendationType.PRACTICE_MISTAKES);
            assertThat(r.target().kind()).isEqualTo("MISTAKES");
            assertThat(r.target().chapterId()).isEqualTo(1L);
        }

        @Test
        void twoMistakesAreNotEnoughSoAnAvailableResourceWins() {
            Ctx c = new Ctx().chapter(1, true, 11L).perf(1, 0.45, PerformanceLevel.WEAK).resource(1, 100, "PHYSICAL_NOTE", false);
            c.mistakesByChapter.put(1L, 2);

            assertThat(strategy.recommend(c.build()).reasonCode()).isEqualTo("WEAK_RESOURCE_AVAILABLE");
        }

        @Test
        void withoutResourcesOrMistakesRetakeTheQuiz() {
            Recommendation r = strategy.recommend(new Ctx().chapter(1, true, 11L).perf(1, 0.45, PerformanceLevel.WEAK).build());

            assertThat(r.reasonCode()).isEqualTo("WEAK_TAKE_QUIZ");
            assertThat(r.target().quizId()).isEqualTo(11L);
        }

        @Test
        void anOwnedVideoIsPreferredOverANote() {
            Ctx c = new Ctx().chapter(1, true, 11L).perf(1, 0.20, PerformanceLevel.WEAK)
                    .resource(1, 100, "PHYSICAL_NOTE", false)
                    .resource(1, 200, "VIDEO", false)
                    .resource(1, 300, "VIDEO", true);

            assertThat(strategy.recommend(c.build()).target().productId()).isEqualTo(300L);
        }

        @Test
        void theLowestAccuracyWeakChapterComesFirst() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L)
                    .perf(1, 0.45, PerformanceLevel.WEAK).perf(2, 0.20, PerformanceLevel.WEAK);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.target().chapterId()).isEqualTo(2L);
            assertThat(r.alternatives()).extracting(a -> a.target().chapterId()).contains(1L);
        }

        @Test
        void equalAccuracyPrefersTheMostRecentlyAnsweredChapter() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L)
                    .perf(1, 0.30, PerformanceLevel.WEAK).perf(2, 0.30, PerformanceLevel.WEAK);
            c.lastAnswer.put(1L, OffsetDateTime.now().minusDays(3));
            c.lastAnswer.put(2L, OffsetDateTime.now().minusHours(1));

            assertThat(strategy.recommend(c.build()).target().chapterId()).isEqualTo(2L);
        }

        @Test
        void equalAccuracyAndNoHistoryFallsBackToTheLowerChapterId() {
            Ctx c = new Ctx().chapter(5, true, 55L).chapter(4, true, 44L)
                    .perf(5, 0.30, PerformanceLevel.WEAK).perf(4, 0.30, PerformanceLevel.WEAK);

            assertThat(strategy.recommend(c.build()).target().chapterId()).isEqualTo(4L);
        }
    }

    @Nested
    @DisplayName("Other rules")
    class Other {
        @Test
        void theFirstUnattemptedChapterIsTheNextStepWhenNothingIsWeak() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L).chapter(3, true, 33L)
                    .perf(1, 0.90, PerformanceLevel.STRONG);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.type()).isEqualTo(RecommendationType.NEXT_CHAPTER);
            assertThat(r.reasonCode()).isEqualTo("NEXT_UNASSESSED_CHAPTER");
            assertThat(r.target().chapterId()).isEqualTo(2L);
        }

        @Test
        void theLowestDevelopingChapterWithAQuizIsPractised() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L).chapter(3, true, null)
                    .perf(1, 0.70, PerformanceLevel.DEVELOPING).perf(2, 0.55, PerformanceLevel.DEVELOPING)
                    .perf(3, 0.51, PerformanceLevel.DEVELOPING);

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.reasonCode()).isEqualTo("DEVELOPING_PRACTICE");
            assertThat(r.target().chapterId()).isEqualTo(2L); // chapter 3 has no quiz
        }

        @Test
        void allStrongAndVerifiedSuggestsTheOverallQuiz() {
            Recommendation r = strategy.recommend(new Ctx().chapter(1, true, 11L).chapter(2, true, 22L)
                    .perf(1, 0.90, PerformanceLevel.STRONG).perf(2, 0.85, PerformanceLevel.STRONG).build());

            assertThat(r.type()).isEqualTo(RecommendationType.TAKE_OVERALL_QUIZ);
        }

        @Test
        void allStrongButUnverifiedRefreshesTheLongestUnpractisedChapter() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L)
                    .perf(1, 0.90, PerformanceLevel.STRONG).perf(2, 0.85, PerformanceLevel.STRONG);
            c.verified = false;
            c.lastAnswer.put(1L, OffsetDateTime.now().minusDays(1));
            c.lastAnswer.put(2L, OffsetDateTime.now().minusDays(9));

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.reasonCode()).isEqualTo("ALL_STRONG_REFRESH");
            assertThat(r.target().chapterId()).isEqualTo(2L);
        }

        @Test
        void practiceableMistakesAreOfferedAsAnAlternative() {
            Ctx c = new Ctx().chapter(1, true, 11L).chapter(2, true, 22L).perf(1, 0.90, PerformanceLevel.STRONG);
            c.practiceableMistakes = 4;

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.alternatives()).extracting(a -> a.reasonCode()).contains("OVERALL_MISTAKES");
        }

        @Test
        void alternativesAreCappedAtThreeAndHaveDistinctTargets() {
            Ctx c = new Ctx();
            for (long i = 1; i <= 6; i++) c.chapter(i, true, i * 11).perf(i, 0.10 + i / 100.0, PerformanceLevel.WEAK);
            c.practiceableMistakes = 2;

            Recommendation r = strategy.recommend(c.build());

            assertThat(r.alternatives()).hasSizeLessThanOrEqualTo(3);
            assertThat(r.alternatives()).extracting(a -> a.target().kind() + ":" + a.target().chapterId())
                    .doesNotHaveDuplicates()
                    .doesNotContain(r.target().kind() + ":" + r.target().chapterId());
        }

        @Test
        void nonParticipatingChaptersAreIgnored() {
            Recommendation r = strategy.recommend(new Ctx().chapter(1, false, 11L).chapter(2, true, 22L)
                    .perf(1, 0.10, PerformanceLevel.WEAK).perf(2, 0.90, PerformanceLevel.STRONG).build());

            assertThat(r.type()).isEqualTo(RecommendationType.TAKE_OVERALL_QUIZ);
        }
    }
}
