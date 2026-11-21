package com.allearning.backend.learning.repository;

import com.allearning.backend.learning.entity.StudentAiAdvice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StudentAiAdviceRepository extends JpaRepository<StudentAiAdvice, Long> {

    Optional<StudentAiAdvice> findByStudentId(Long studentId);

    void deleteByStudentId(Long studentId);
}
