package com.allearning.backend.ai.repository;

import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.entity.AiUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, Long> {

    /**
     * Counts the number of AI calls made by a user for a specific feature after the given timestamp
     * (used for rolling 24-hour student rate limits).
     */
    long countByUserIdAndFeatureAndCreatedAtAfter(Long userId, AiFeature feature, OffsetDateTime after);

    /**
     * Finds entries for a user & feature within a window, ordered by oldest first (to compute retry-after).
     */
    List<AiUsageLog> findByUserIdAndFeatureAndCreatedAtAfterOrderByCreatedAtAsc(
            Long userId,
            AiFeature feature,
            OffsetDateTime after
    );

    /**
     * Finds the most recent AI call for a user and feature (used for STUDY_ADVICE minimum interval).
     */
    Optional<AiUsageLog> findFirstByUserIdAndFeatureOrderByCreatedAtDesc(Long userId, AiFeature feature);

    /**
     * Finds all usage log rows within a date range for admin reporting.
     */
    List<AiUsageLog> findByCreatedAtBetweenOrderByCreatedAtAsc(OffsetDateTime from, OffsetDateTime to);

    /**
     * Counts all AI calls across all users and features within a date range (used for global daily call cap).
     */
    long countByCreatedAtBetween(OffsetDateTime from, OffsetDateTime to);

    /**
     * Aggregation for admin dashboard usage report.
     */
    @Query("SELECT FUNCTION('date', a.createdAt) as logDate, a.feature as feature, " +
           "COUNT(a) as callCount, SUM(COALESCE(a.inputTokens, 0)) as totalInputTokens, " +
           "SUM(COALESCE(a.outputTokens, 0)) as totalOutputTokens " +
           "FROM AiUsageLog a " +
           "WHERE a.createdAt >= :from AND a.createdAt <= :to " +
           "GROUP BY FUNCTION('date', a.createdAt), a.feature " +
           "ORDER BY FUNCTION('date', a.createdAt) ASC")
    List<Object[]> aggregateDailyUsageByFeature(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );
}
