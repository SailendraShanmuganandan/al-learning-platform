package com.allearning.backend.admin.dto;

import com.allearning.backend.auth.UserRole;
import jakarta.validation.constraints.NotNull;

public record UpdateUserRoleRequest(
        @NotNull(message = "User role is required")
        UserRole role
) {}
