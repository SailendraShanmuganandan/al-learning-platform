package com.allearning.backend.admin.service;

import com.allearning.backend.admin.dto.AdminUserDetailResponse;
import com.allearning.backend.admin.dto.AdminUserSummaryResponse;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.classes.repository.ClassRegistrationRepository;
import com.allearning.backend.commerce.repository.OrderRepository;
import com.allearning.backend.learning.entity.DiagnosticAssessment;
import com.allearning.backend.learning.entity.QuizAttempt;
import com.allearning.backend.learning.entity.StudySession;
import com.allearning.backend.learning.repository.DiagnosticAssessmentRepository;
import com.allearning.backend.learning.repository.QuizAttemptRepository;
import com.allearning.backend.learning.repository.StudySessionRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class AdminUserServiceImpl implements AdminUserService {

    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final ClassRegistrationRepository classRegistrationRepository;
    private final QuizAttemptRepository quizAttemptRepository;
    private final StudySessionRepository studySessionRepository;
    private final DiagnosticAssessmentRepository diagnosticAssessmentRepository;

    public AdminUserServiceImpl(
            UserRepository userRepository,
            OrderRepository orderRepository,
            ClassRegistrationRepository classRegistrationRepository,
            QuizAttemptRepository quizAttemptRepository,
            StudySessionRepository studySessionRepository,
            DiagnosticAssessmentRepository diagnosticAssessmentRepository
    ) {
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.classRegistrationRepository = classRegistrationRepository;
        this.quizAttemptRepository = quizAttemptRepository;
        this.studySessionRepository = studySessionRepository;
        this.diagnosticAssessmentRepository = diagnosticAssessmentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminUserSummaryResponse> getUsers(
            String search,
            UserRole role,
            AccountStatus status,
            Boolean emailVerified,
            Pageable pageable
    ) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                Predicate nameMatch = cb.like(cb.lower(root.get("fullName")), pattern);
                Predicate emailMatch = cb.like(cb.lower(root.get("email")), pattern);
                predicates.add(cb.or(nameMatch, emailMatch));
            }

            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("accountStatus"), status));
            }

            if (emailVerified != null) {
                predicates.add(cb.equal(root.get("emailVerified"), emailVerified));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return userRepository.findAll(spec, pageable).map(AdminUserSummaryResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserById(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found with id: " + userId));

        long orderCount = orderRepository.countByUserId(userId);
        long classRegistrationCount = classRegistrationRepository.countByUserId(userId);

        // Find latest learning activity
        OffsetDateTime latestActivityAt = null;
        String latestActivityType = null;

        Optional<QuizAttempt> latestQuiz = quizAttemptRepository.findFirstByUserIdOrderByStartedAtDesc(userId);
        if (latestQuiz.isPresent() && latestQuiz.get().getStartedAt() != null) {
            latestActivityAt = latestQuiz.get().getStartedAt();
            latestActivityType = "QUIZ_ATTEMPT";
        }

        Optional<StudySession> latestSession = studySessionRepository.findFirstByUserIdOrderByStartedAtDesc(userId);
        if (latestSession.isPresent() && latestSession.get().getStartedAt() != null) {
            OffsetDateTime sessionStart = latestSession.get().getStartedAt();
            if (latestActivityAt == null || sessionStart.isAfter(latestActivityAt)) {
                latestActivityAt = sessionStart;
                latestActivityType = "STUDY_SESSION";
            }
        }

        Optional<DiagnosticAssessment> latestDiag = diagnosticAssessmentRepository.findFirstByUserIdOrderByStartedAtDesc(userId);
        if (latestDiag.isPresent() && latestDiag.get().getStartedAt() != null) {
            OffsetDateTime diagStart = latestDiag.get().getStartedAt();
            if (latestActivityAt == null || diagStart.isAfter(latestActivityAt)) {
                latestActivityAt = diagStart;
                latestActivityType = "DIAGNOSTIC_ASSESSMENT";
            }
        }

        return AdminUserDetailResponse.from(
                user,
                orderCount,
                classRegistrationCount,
                latestActivityAt,
                latestActivityType
        );
    }

    @Override
    public AdminUserDetailResponse updateUserStatus(Long currentAdminId, Long targetUserId, AccountStatus newStatus) {
        if (newStatus == null || (newStatus != AccountStatus.ACTIVE && newStatus != AccountStatus.SUSPENDED)) {
            throw new IllegalArgumentException("Status can only be set to ACTIVE or SUSPENDED");
        }

        if (currentAdminId != null && currentAdminId.equals(targetUserId)) {
            throw new IllegalArgumentException("An administrator cannot suspend their own account");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found with id: " + targetUserId));

        user.setAccountStatus(newStatus);
        userRepository.save(user);

        return getUserById(targetUserId);
    }

    @Override
    public AdminUserDetailResponse updateUserRole(Long currentAdminId, Long targetUserId, UserRole newRole) {
        if (newRole == null) {
            throw new IllegalArgumentException("User role is required");
        }

        if (currentAdminId != null && currentAdminId.equals(targetUserId)) {
            throw new IllegalArgumentException("An administrator cannot change their own role");
        }

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found with id: " + targetUserId));

        if (user.getRole() == UserRole.ADMIN && newRole == UserRole.STUDENT) {
            long adminCount = userRepository.countByRoleAndAccountStatusNot(UserRole.ADMIN, AccountStatus.DELETED);
            if (adminCount <= 1) {
                throw new IllegalArgumentException("Cannot demote the last remaining administrator");
            }
        }

        user.setRole(newRole);
        userRepository.save(user);

        return getUserById(targetUserId);
    }
}
