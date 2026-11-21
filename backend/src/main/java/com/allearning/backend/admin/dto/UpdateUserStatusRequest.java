package com.allearning.backend.admin.dto;

import com.allearning.backend.auth.AccountStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateUserStatusRequest(
        @NotNull(message = "Account status is required")
        AccountStatus status
) {}
