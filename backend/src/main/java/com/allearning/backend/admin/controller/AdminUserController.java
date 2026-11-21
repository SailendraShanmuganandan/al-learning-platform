package com.allearning.backend.admin.controller;

import com.allearning.backend.admin.dto.AdminUserDetailResponse;
import com.allearning.backend.admin.dto.AdminUserSummaryResponse;
import com.allearning.backend.admin.dto.UpdateUserRoleRequest;
import com.allearning.backend.admin.dto.UpdateUserStatusRequest;
import com.allearning.backend.admin.service.AdminUserService;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRole;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public ResponseEntity<Page<AdminUserSummaryResponse>> getUsers(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "role", required = false) UserRole role,
            @RequestParam(name = "status", required = false) AccountStatus status,
            @RequestParam(name = "emailVerified", required = false) Boolean emailVerified,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(adminUserService.getUsers(search, role, status, emailVerified, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminUserDetailResponse> getUserById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(adminUserService.getUserById(id));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<AdminUserDetailResponse> updateUserStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal User currentAdmin
    ) {
        Long currentAdminId = currentAdmin != null ? currentAdmin.getUserId() : null;
        return ResponseEntity.ok(adminUserService.updateUserStatus(currentAdminId, id, request.status()));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<AdminUserDetailResponse> updateUserRole(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateUserRoleRequest request,
            @AuthenticationPrincipal User currentAdmin
    ) {
        Long currentAdminId = currentAdmin != null ? currentAdmin.getUserId() : null;
        return ResponseEntity.ok(adminUserService.updateUserRole(currentAdminId, id, request.role()));
    }
}
