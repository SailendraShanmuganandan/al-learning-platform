package com.allearning.backend.admin.dto;

import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRole;

import java.time.OffsetDateTime;

public record AdminUserDetailResponse(
        Long userId,
        String fullName,
        String email,
        String phone,
        UserRole role,
        AccountStatus accountStatus,
        boolean emailVerified,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        long orderCount,
        long classRegistrationCount,
        OffsetDateTime lastLearningActivityAt,
        String lastLearningActivityType
) {
    public static AdminUserDetailResponse from(
            User user,
            long orderCount,
            long classRegistrationCount,
            OffsetDateTime lastLearningActivityAt,
            String lastLearningActivityType
    ) {
        return new AdminUserDetailResponse(
                user.getUserId(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                user.getRole(),
                user.getAccountStatus(),
                user.isEmailVerified(),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                orderCount,
                classRegistrationCount,
                lastLearningActivityAt,
                lastLearningActivityType
        );
    }
}
