package com.shopverse.userservice.controller;

import com.shopverse.userservice.dto.AdminAuditLogResponse;
import com.shopverse.userservice.dto.AdminCreateUserRequest;
import com.shopverse.userservice.dto.AdminRevokeSessionsRequest;
import com.shopverse.userservice.dto.AdminUpdateUserStatusRequest;
import com.shopverse.userservice.dto.AdminUserMetricsResponse;
import com.shopverse.userservice.dto.PagedResponse;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.dto.UserSessionRevocationResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.service.AdminAuditLogService;
import com.shopverse.userservice.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Users", description = "Administrative user directory, lifecycle governance, session revocation, and audit logs")
@SecurityRequirement(name = "BearerAuth")
public class AdminUserController {

    private final UserService userService;
    private final AdminAuditLogService auditLogService;

    public AdminUserController(UserService userService, AdminAuditLogService auditLogService) {
        this.userService = userService;
        this.auditLogService = auditLogService;
    }

    @GetMapping
    @Operation(summary = "List and search users", description = "Paginated directory search across name, email, role, and lifecycle status")
    public ResponseEntity<PagedResponse<UserResponse>> searchUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return ResponseEntity.ok(userService.searchUsersForAdmin(q, role, status, page, size, sort));
    }

    @GetMapping("/metrics")
    @Operation(summary = "Get user metrics summary", description = "Returns aggregate counts grouped by lifecycle status and role")
    public ResponseEntity<AdminUserMetricsResponse> getUserMetrics() {
        return ResponseEntity.ok(userService.getUserMetricsForAdmin());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get user by ID", description = "Retrieves full administrative user record")
    public ResponseEntity<UserResponse> getUserById(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getUserByIdForAdmin(id));
    }

    @PostMapping
    @Operation(summary = "Create customer account", description = "Creates an active customer (USER role only) account from the admin console")
    public ResponseEntity<UserResponse> createCustomerUser(@Valid @RequestBody AdminCreateUserRequest request) {
        UserResponse created = userService.createCustomerUserForAdmin(request);
        return ResponseEntity.created(URI.create("/api/v1/admin/users/" + created.id())).body(created);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update user lifecycle status", description = "Updates user status (ACTIVE, INACTIVE, SUSPENDED, DEACTIVATED, DELETED), revoking active sessions on non-ACTIVE transition")
    public ResponseEntity<UserResponse> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateUserStatusRequest request) {
        return ResponseEntity.ok(userService.updateUserStatusForAdmin(id, request.status(), request.reason()));
    }

    @PostMapping("/{id}/revoke-sessions")
    @Operation(summary = "Revoke all refresh sessions for user", description = "Terminates all active refresh tokens for a user account")
    public ResponseEntity<UserSessionRevocationResponse> revokeUserSessions(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) AdminRevokeSessionsRequest request) {
        String reason = request != null ? request.reason() : null;
        return ResponseEntity.ok(userService.revokeSessionsForAdmin(id, reason));
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "List user-domain admin audit logs", description = "Retrieves immutable user administration audit events")
    public ResponseEntity<PagedResponse<AdminAuditLogResponse>> getAuditLogs(
            @RequestParam(required = false) String actionType,
            @RequestParam(required = false) String actorEmail,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(auditLogService.searchLogs(actionType, actorEmail, q, from, to, page, size));
    }
}
