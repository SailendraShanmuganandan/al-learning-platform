package com.allearning.backend.ai.guard;

import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.common.exception.AccountDisabledException;
import com.allearning.backend.common.exception.EmailNotVerifiedException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Access guard enforcing eligibility prerequisites for AI features (FR-AI-02).
 * <p>
 * Requirements:
 * 1. Account must be ACTIVE (not SUSPENDED or DELETED) -> 403 Forbidden via {@link AccountDisabledException}.
 * 2. Email must be verified -> 403 Forbidden with distinct code "EMAIL_NOT_VERIFIED" via {@link EmailNotVerifiedException}.
 */
@Component
public class AiAccessGuard {

    private final UserRepository userRepository;

    public AiAccessGuard(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public boolean isEligible(Long userId) {
        if (userId == null) {
            return false;
        }
        return userRepository.findById(userId)
                .map(u -> u.getAccountStatus() == AccountStatus.ACTIVE && u.isEmailVerified())
                .orElse(false);
    }

    /**
     * Checks eligibility for a given {@link User} entity.
     */
    public void checkAccess(User user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new AccountDisabledException("Your account is suspended or inactive. AI features are unavailable.");
        }

        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException("Email verification is required to use AI features.");
        }
    }

    /**
     * Checks eligibility by user ID.
     */
    public void checkAccess(Long userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        checkAccess(user);
    }
}
