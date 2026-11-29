package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.AdminCreateUserRequest;
import com.shopverse.userservice.dto.AdminUserMetricsResponse;
import com.shopverse.userservice.dto.PagedResponse;
import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.dto.UserSessionRevocationResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.event.UserRegisteredInternalEvent;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.exception.UserAlreadyExistsException;
import com.shopverse.userservice.exception.UserConflictException;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "name", "email", "role", "status", "createdAt", "updatedAt");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final UserOutboxService userOutboxService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AdminAuditLogService adminAuditLogService;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            UserOutboxService userOutboxService) {
        this(userRepository, passwordEncoder, eventPublisher, userOutboxService, null, null);
    }

    @Autowired
    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            UserOutboxService userOutboxService,
            RefreshTokenRepository refreshTokenRepository,
            AdminAuditLogService adminAuditLogService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.userOutboxService = userOutboxService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.adminAuditLogService = adminAuditLogService;
    }

    @Override
    @Transactional
    public UserResponse registerUser(UserRegistrationRequest request) {
        return createCustomerAccount(
                request.getName(),
                request.getEmail(),
                request.getPhone(),
                request.getPassword(),
                "SYSTEM",
                false,
                null
        );
    }

    @Override
    @Transactional
    public UserResponse createCustomerUserForAdmin(AdminCreateUserRequest request) {
        return createCustomerAccount(
                request.name(),
                request.email(),
                request.phone(),
                request.password(),
                getCurrentActor(),
                true,
                "Created customer account from admin console"
        );
    }

    private UserResponse createCustomerAccount(
            String name,
            String email,
            String phone,
            String rawPassword,
            String modifiedBy,
            boolean recordAdminAudit,
            String auditReason) {
        String normalizedEmail = email.toLowerCase().trim();
        String normalizedPhone = phone != null ? phone.trim() : null;
        log.info("Attempting to register user with email: {}", normalizedEmail);

        if (userRepository.existsByEmail(normalizedEmail)) {
            log.warn("Registration rejected: email {} is already in use", normalizedEmail);
            throw new UserAlreadyExistsException("User with email '" + normalizedEmail + "' already exists");
        }

        if (normalizedPhone != null && !normalizedPhone.isEmpty() && userRepository.existsByPhone(normalizedPhone)) {
            log.warn("Registration rejected: phone number {} is already in use", normalizedPhone);
            throw new UserAlreadyExistsException("User with phone number '" + normalizedPhone + "' already exists");
        }

        String encodedPassword = passwordEncoder.encode(rawPassword);
        User user = User.createNew(name.trim(), normalizedEmail, normalizedPhone, encodedPassword, modifiedBy);

        try {
            User savedUser = userRepository.save(user);
            log.info("Successfully registered user with id: {}, role: {}, status: {}", savedUser.getId(), savedUser.getRole(), savedUser.getStatus());
            userOutboxService.scheduleUserRegistered(savedUser.getId(), savedUser.getName(), savedUser.getEmail());
            eventPublisher.publishEvent(new UserRegisteredInternalEvent(savedUser.getId(), savedUser.getName(), savedUser.getEmail()));
            if (recordAdminAudit && adminAuditLogService != null) {
                adminAuditLogService.record(
                        "USER_CREATED",
                        "USER",
                        String.valueOf(savedUser.getId()),
                        null,
                        "email=" + savedUser.getEmail() + ",role=" + savedUser.getRole() + ",status=" + savedUser.getStatus(),
                        auditReason
                );
            }
            return UserResponse.fromEntity(savedUser);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Database unique constraint violation on registration for email: {}", normalizedEmail);
            throw new UserAlreadyExistsException("User registration conflict: email or phone number is already registered");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        enforceIdOwnershipBeforeLookup(id);
        log.debug("Fetching user by id: {}", id);
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));
        enforceEmailOwnershipAfterLookup(user);
        return UserResponse.fromEntity(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserByEmail(String email) {
        String normalizedEmail = email.toLowerCase().trim();
        enforceEmailQueryOwnership(normalizedEmail);
        log.debug("Fetching user by email: {}", normalizedEmail);
        return userRepository.findByEmail(normalizedEmail)
                .map(UserResponse::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("User with email '" + normalizedEmail + "' not found"));
    }

    @Override
    @Transactional
    public UserResponse updateUser(Long id, UserProfileUpdateRequest request) {
        String actor = getCurrentActor();
        boolean isAdmin = isCurrentUserAdmin();
        enforceIdOwnershipBeforeLookup(id);
        log.info("Attempting to update profile for user id: {} by actor: {}", id, actor);

        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));

        enforceEmailOwnershipAfterLookup(user);

        if (user.getStatus() == UserStatus.DELETED) {
            if (!isAdmin) {
                log.warn("Non-admin actor {} attempted to update deleted user id: {}", actor, id);
                throw new AccessDeniedException("Cannot update a deleted user account");
            }
            if (request.getStatus() == null || request.getStatus() == UserStatus.DELETED) {
                log.warn("Admin actor {} attempted to modify deleted user id: {} without reactivating", actor, id);
                throw new UserConflictException("Cannot update a deleted user without changing status to ACTIVE or INACTIVE");
            }
        }

        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            user.setName(request.getName().trim());
        }

        if (request.getPhone() != null) {
            String trimmedPhone = request.getPhone().trim();
            if (!trimmedPhone.isEmpty() && !trimmedPhone.equals(user.getPhone())) {
                if (userRepository.existsByPhone(trimmedPhone)) {
                    log.warn("Profile update rejected: phone number {} is already in use", trimmedPhone);
                    throw new UserAlreadyExistsException("Phone number '" + trimmedPhone + "' is already in use");
                }
                user.setPhone(trimmedPhone);
            } else if (trimmedPhone.isEmpty()) {
                user.setPhone(null);
            }
        }

        Role originalRole = user.getRole();
        UserStatus originalStatus = user.getStatus();
        boolean wasActiveAdmin = (originalRole == Role.ADMIN && originalStatus == UserStatus.ACTIVE);

        if (request.getRole() != null && request.getRole() != originalRole) {
            if (!isAdmin) {
                log.warn("Non-admin actor {} attempted to change role for user id: {} to {}", actor, id, request.getRole());
                throw new AccessDeniedException("Only administrators can modify user role");
            }
            if (wasActiveAdmin && request.getRole() != Role.ADMIN) {
                long activeAdminCount = userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE);
                if (activeAdminCount <= 1) {
                    log.warn("Attempt to demote the last remaining active administrator (user id: {})", id);
                    throw new UserConflictException("Cannot demote the last remaining active administrator");
                }
            }
            if (isTargetingSelf(user)) {
                throw new UserConflictException("Administrators cannot modify their own role");
            }
            log.info("Role change for user id: {} from {} to {} by admin: {}", id, originalRole, request.getRole(), actor);
            user.setRole(request.getRole());
        }

        if (request.getStatus() != null && request.getStatus() != originalStatus) {
            if (!isAdmin) {
                log.warn("Non-admin actor {} attempted to change status for user id: {} to {}", actor, id, request.getStatus());
                throw new AccessDeniedException("Only administrators can modify account status");
            }
            if (wasActiveAdmin && request.getStatus() != UserStatus.ACTIVE) {
                long activeAdminCount = userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE);
                if (activeAdminCount <= 1) {
                    log.warn("Attempt to deactivate the last remaining active administrator (user id: {})", id);
                    throw new UserConflictException("Cannot deactivate the last remaining active administrator");
                }
            }
            if (isTargetingSelf(user) && request.getStatus() != UserStatus.ACTIVE) {
                throw new UserConflictException("Administrators cannot deactivate or suspend their own account");
            }
            log.info("Status change for user id: {} from {} to {} by admin: {}", id, originalStatus, request.getStatus(), actor);
            user.setStatus(request.getStatus());
            if (request.getStatus() != UserStatus.ACTIVE) {
                revokeTokensSafely(user.getId());
            }
        }

        user.setModifiedBy(actor);
        User updatedUser = userRepository.save(user);
        if (isAdmin && adminAuditLogService != null && (originalStatus != updatedUser.getStatus() || originalRole != updatedUser.getRole())) {
            adminAuditLogService.record(
                    "USER_PROFILE_ADMIN_UPDATED",
                    "USER",
                    String.valueOf(updatedUser.getId()),
                    "role=" + originalRole + ",status=" + originalStatus,
                    "role=" + updatedUser.getRole() + ",status=" + updatedUser.getStatus(),
                    "Updated via admin profile mutation"
            );
        }
        return UserResponse.fromEntity(updatedUser);
    }

    @Override
    @Transactional
    public void deactivateUser(Long id) {
        String actor = getCurrentActor();
        log.info("Attempting to deactivate/delete user id: {} by admin: {}", id, actor);
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));

        if (user.getStatus() == UserStatus.DELETED) {
            log.info("User id: {} is already deactivated/deleted", id);
            return;
        }

        if (user.getRole() == Role.ADMIN && user.getStatus() == UserStatus.ACTIVE) {
            long activeAdminCount = userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE);
            if (activeAdminCount <= 1) {
                log.warn("Attempt to delete/deactivate the last remaining active administrator (user id: {})", id);
                throw new UserConflictException("Cannot delete or deactivate the last remaining active administrator");
            }
        }

        if (isTargetingSelf(user)) {
            throw new UserConflictException("Administrators cannot delete or deactivate their own account");
        }

        UserStatus previousStatus = user.getStatus();
        user.setStatus(UserStatus.DELETED);
        user.setModifiedBy(actor);
        userRepository.save(user);
        revokeTokensSafely(user.getId());
        if (adminAuditLogService != null) {
            adminAuditLogService.record(
                    "USER_DELETED",
                    "USER",
                    String.valueOf(user.getId()),
                    "status=" + previousStatus,
                    "status=" + UserStatus.DELETED,
                    "Soft deleted user account"
            );
        }
        log.info("Successfully changed status to DELETED for user id: {} by actor: {}", id, actor);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> searchUsersForAdmin(String q, Role role, UserStatus status, int page, int size, String sort) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, parseSort(sort));

        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(root.get("phone")), pattern)
                ));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<UserResponse> result = userRepository.findAll(spec, pageable).map(UserResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserByIdForAdmin(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));
        return UserResponse.fromEntity(user);
    }

    @Override
    @Transactional
    public UserResponse updateUserStatusForAdmin(Long id, UserStatus targetStatus, String reason) {
        String actor = getCurrentActor();
        User user = userRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));

        UserStatus previousStatus = user.getStatus();
        if (previousStatus == targetStatus) {
            return UserResponse.fromEntity(user);
        }

        if (user.getRole() == Role.ADMIN && previousStatus == UserStatus.ACTIVE && targetStatus != UserStatus.ACTIVE) {
            long activeAdminCount = userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE);
            if (activeAdminCount <= 1) {
                throw new UserConflictException("Cannot deactivate the last remaining active administrator");
            }
        }

        if (isTargetingSelf(user)) {
            throw new UserConflictException("Administrators cannot modify or deactivate their own account status");
        }

        user.setStatus(targetStatus);
        user.setModifiedBy(actor);
        User updated = userRepository.save(user);

        if (targetStatus != UserStatus.ACTIVE) {
            revokeTokensSafely(updated.getId());
        }

        if (adminAuditLogService != null) {
            adminAuditLogService.record(
                    "USER_STATUS_CHANGED",
                    "USER",
                    String.valueOf(updated.getId()),
                    "status=" + previousStatus,
                    "status=" + targetStatus,
                    reason
            );
        }

        return UserResponse.fromEntity(updated);
    }

    @Override
    @Transactional
    public UserSessionRevocationResponse revokeSessionsForAdmin(Long id, String reason) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User with id " + id + " not found"));

        int revokedCount = revokeTokensSafely(user.getId());
        if (adminAuditLogService != null) {
            adminAuditLogService.record(
                    "USER_SESSIONS_REVOKED",
                    "USER",
                    String.valueOf(user.getId()),
                    null,
                    "revokedActiveTokens=" + revokedCount,
                    reason != null && !reason.isBlank() ? reason : "Manual session revocation by administrator"
            );
        }

        return new UserSessionRevocationResponse(
                user.getId(),
                revokedCount,
                "Revoked " + revokedCount + " active refresh session(s) for user " + user.getId()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserMetricsResponse getUserMetricsForAdmin() {
        return new AdminUserMetricsResponse(
                userRepository.count(),
                userRepository.countByStatus(UserStatus.ACTIVE),
                userRepository.countByStatus(UserStatus.INACTIVE),
                userRepository.countByStatus(UserStatus.SUSPENDED),
                userRepository.countByStatus(UserStatus.DEACTIVATED),
                userRepository.countByStatus(UserStatus.DELETED),
                userRepository.countByRole(Role.ADMIN),
                userRepository.countByRole(Role.USER)
        );
    }

    private Sort parseSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        String[] parts = sortParam.split(",");
        String field = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            field = "createdAt";
        }
        Sort.Direction direction = (parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim()))
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(direction, field);
    }

    private int revokeTokensSafely(Long userId) {
        if (refreshTokenRepository == null || userId == null) {
            return 0;
        }
        return refreshTokenRepository.revokeActiveTokensByUserId(userId);
    }

    private void enforceIdOwnershipBeforeLookup(Long targetUserId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()) || isCurrentUserAdmin()) {
            return;
        }
        Long currentUserId = extractAuthenticatedUserId(auth);
        if (currentUserId != null && !currentUserId.equals(targetUserId)) {
            throw new AccessDeniedException("You do not have permission to access or modify another user's profile");
        }
    }

    private void enforceEmailOwnershipAfterLookup(User targetUser) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()) || isCurrentUserAdmin()) {
            return;
        }
        Long currentUserId = extractAuthenticatedUserId(auth);
        if (currentUserId != null) {
            if (!currentUserId.equals(targetUser.getId())) {
                throw new AccessDeniedException("You do not have permission to access or modify another user's profile");
            }
            return;
        }
        String principalName = auth.getName();
        if (principalName == null || !principalName.equalsIgnoreCase(targetUser.getEmail())) {
            throw new AccessDeniedException("You do not have permission to access or modify another user's profile");
        }
    }

    private void enforceEmailQueryOwnership(String normalizedEmail) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName()) || isCurrentUserAdmin()) {
            return;
        }
        String currentEmail = extractAuthenticatedEmail(auth);
        if (currentEmail == null || !currentEmail.equalsIgnoreCase(normalizedEmail)) {
            throw new AccessDeniedException("You do not have permission to access another user's profile");
        }
    }

    private boolean isTargetingSelf(User targetUser) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            return false;
        }
        Long currentUserId = extractAuthenticatedUserId(auth);
        if (currentUserId != null && currentUserId.equals(targetUser.getId())) {
            return true;
        }
        String currentEmail = extractAuthenticatedEmail(auth);
        return currentEmail != null && currentEmail.equalsIgnoreCase(targetUser.getEmail());
    }

    private Long extractAuthenticatedUserId(Authentication auth) {
        if (auth.getPrincipal() instanceof Jwt jwt) {
            try {
                return Long.valueOf(jwt.getSubject());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String extractAuthenticatedEmail(Authentication auth) {
        if (auth.getPrincipal() instanceof Jwt jwt) {
            String email = jwt.getClaimAsString("email");
            if (email != null && !email.isBlank()) {
                return email;
            }
        }
        return auth.getName();
    }

    private String getCurrentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            if (auth.getPrincipal() instanceof Jwt jwt) {
                String email = jwt.getClaimAsString("email");
                if (email != null && !email.isBlank()) {
                    return email;
                }
            }
            return auth.getName();
        }
        return "SYSTEM";
    }

    private boolean isCurrentUserAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
    }
}
