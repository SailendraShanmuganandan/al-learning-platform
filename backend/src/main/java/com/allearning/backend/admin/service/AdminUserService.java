package com.allearning.backend.admin.service;

import com.allearning.backend.admin.dto.AdminUserDetailResponse;
import com.allearning.backend.admin.dto.AdminUserSummaryResponse;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.UserRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AdminUserService {

    Page<AdminUserSummaryResponse> getUsers(
            String search,
            UserRole role,
            AccountStatus status,
            Boolean emailVerified,
            Pageable pageable
    );

    AdminUserDetailResponse getUserById(Long userId);

    AdminUserDetailResponse updateUserStatus(Long currentAdminId, Long targetUserId, AccountStatus newStatus);

    AdminUserDetailResponse updateUserRole(Long currentAdminId, Long targetUserId, UserRole newRole);
}
