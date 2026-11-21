package com.allearning.backend.ai;

import com.allearning.backend.ai.guard.AiAccessGuard;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.common.exception.AccountDisabledException;
import com.allearning.backend.common.exception.EmailNotVerifiedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class AiAccessGuardTest {

    private final UserRepository userRepository = Mockito.mock(UserRepository.class);
    private final AiAccessGuard accessGuard = new AiAccessGuard(userRepository);

    @Test
    @DisplayName("Active verified user passes AI access guard")
    void shouldAllowActiveVerifiedUser() {
        User user = new User("Student A", "student@example.com", "hash", "0771234567", UserRole.STUDENT, AccountStatus.ACTIVE);
        user.setEmailVerified(true);

        assertDoesNotThrow(() -> accessGuard.checkAccess(user));
    }

    @Test
    @DisplayName("Unverified email throws EmailNotVerifiedException with distinct code EMAIL_NOT_VERIFIED")
    void shouldBlockUnverifiedEmail() {
        User user = new User("Student B", "unverified@example.com", "hash", "0771234567", UserRole.STUDENT, AccountStatus.ACTIVE);
        user.setEmailVerified(false);

        EmailNotVerifiedException ex = assertThrows(EmailNotVerifiedException.class, () -> accessGuard.checkAccess(user));
        assertEquals("EMAIL_NOT_VERIFIED", ex.getErrorCode());
    }

    @Test
    @DisplayName("Suspended user throws AccountDisabledException")
    void shouldBlockSuspendedUser() {
        User user = new User("Suspended User", "suspended@example.com", "hash", "0771234567", UserRole.STUDENT, AccountStatus.SUSPENDED);
        user.setEmailVerified(true);

        assertThrows(AccountDisabledException.class, () -> accessGuard.checkAccess(user));
    }

    @Test
    @DisplayName("Deleted user throws AccountDisabledException")
    void shouldBlockDeletedUser() {
        User user = new User("Deleted User", "deleted@example.com", "hash", "0771234567", UserRole.STUDENT, AccountStatus.DELETED);
        user.setEmailVerified(true);

        assertThrows(AccountDisabledException.class, () -> accessGuard.checkAccess(user));
    }

    @Test
    @DisplayName("Null user throws 401 Unauthorized ResponseStatusException")
    void shouldBlockNullUser() {
        assertThrows(ResponseStatusException.class, () -> accessGuard.checkAccess((User) null));
    }
}
