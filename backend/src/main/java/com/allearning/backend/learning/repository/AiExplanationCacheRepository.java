package com.allearning.backend.learning.repository;

import com.allearning.backend.learning.entity.AiExplanationCache;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AiExplanationCacheRepository extends JpaRepository<AiExplanationCache, Long> {

    Optional<AiExplanationCache> findByQuestionIdAndSelectedOptionId(Long questionId, Long selectedOptionId);

    boolean existsByQuestionIdAndSelectedOptionId(Long questionId, Long selectedOptionId);

    @Modifying
    @Query("DELETE FROM AiExplanationCache c WHERE c.questionId = :questionId")
    void deleteByQuestionId(@Param("questionId") Long questionId);
}
