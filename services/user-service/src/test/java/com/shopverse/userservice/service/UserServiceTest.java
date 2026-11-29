package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.exception.UserAlreadyExistsException;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.event.UserRegisteredInternalEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private UserOutboxService userOutboxService;

    @InjectMocks
    private UserServiceImpl userService;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        sampleUser = new User(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @Test
    @DisplayName("registerUser: registers user with name, email, phone, role USER, status ACTIVE, and modified_by SYSTEM (all 9 fields returned)")
    void registerUser_Success() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "Jane.Doe@Example.com",
                "+1-555-0100"
        );

        when(userRepository.existsByEmail("jane.doe@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("+1-555-0100")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("$2a$12$mockEncodedHash");
        when(userRepository.save(any(User.class))).thenReturn(sampleUser);

        UserResponse response = userService.registerUser(request);

        assertThat(response).isNotNull();
        // Verify all 9 business/audit fields are returned
        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.name()).isEqualTo("Jane Doe");
        assertThat(response.email()).isEqualTo("jane.doe@example.com");
        assertThat(response.phone()).isEqualTo("+1-555-0100");
        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.modifiedBy()).isEqualTo("SYSTEM");
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.updatedAt()).isNotNull();

        verify(userRepository).existsByEmail("jane.doe@example.com");
        verify(userRepository).existsByPhone("+1-555-0100");
        verify(userRepository).save(any(User.class));
        verify(userOutboxService).scheduleUserRegistered(1L, "Jane Doe", "jane.doe@example.com");
    }

    @Test
    @DisplayName("registerUser: hashes raw password with BCrypt encoder and strictly assigns Role.USER")
    void registerUser_EncodesPasswordAndForcesRoleUser() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Secure User",
                "secure@example.com",
                "+1-555-0999",
                "MyPlainPassword123!"
        );

        when(userRepository.existsByEmail("secure@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("+1-555-0999")).thenReturn(false);
        when(passwordEncoder.encode("MyPlainPassword123!")).thenReturn("$2a$12$secureBCryptHashOutput");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.registerUser(request);

        assertThat(response.role()).isEqualTo(Role.USER);
        verify(passwordEncoder).encode("MyPlainPassword123!");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User savedEntity = captor.getValue();

        assertThat(savedEntity.getRole()).isEqualTo(Role.USER);
        assertThat(savedEntity.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(savedEntity.getModifiedBy()).isEqualTo("SYSTEM");
        assertThat(savedEntity.getPasswordHash()).isEqualTo("$2a$12$secureBCryptHashOutput");
    }

    @Test
    @DisplayName("registerUser: throws UserAlreadyExistsException when email already exists")
    void registerUser_DuplicateEmail_ThrowsConflict() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100"
        );

        when(userRepository.existsByEmail("jane.doe@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(request))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessageContaining("jane.doe@example.com");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("registerUser: throws UserAlreadyExistsException when phone already exists")
    void registerUser_DuplicatePhone_ThrowsConflict() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "unique.email@example.com",
                "+1-555-0100"
        );

        when(userRepository.existsByEmail("unique.email@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("+1-555-0100")).thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(request))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessageContaining("+1-555-0100");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("registerUser: translates DataIntegrityViolationException to UserAlreadyExistsException on concurrent race")
    void registerUser_DataIntegrityViolation_ThrowsConflict() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Race User",
                "race@example.com",
                "+1-555-0999"
        );

        when(userRepository.existsByEmail("race@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("+1-555-0999")).thenReturn(false);
        when(passwordEncoder.encode(any())).thenReturn("$2a$12$mockEncodedHash");
        when(userRepository.save(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("Violation of UNIQUE KEY constraint"));

        assertThatThrownBy(() -> userService.registerUser(request))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessageContaining("already registered");
    }

    @Test
    @DisplayName("getUserById: returns UserResponse when user exists")
    void getUserById_Success() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));

        UserResponse response = userService.getUserById(1L);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.email()).isEqualTo("jane.doe@example.com");
        verify(userRepository).findById(1L);
    }

    @Test
    @DisplayName("getUserById: throws ResourceNotFoundException when user is not found")
    void getUserById_NotFound_ThrowsException() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserById(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");

        verify(userRepository).findById(99L);
    }

    @Test
    @DisplayName("getUserByEmail: normalizes email and returns UserResponse when user exists")
    void getUserByEmail_Success() {
        when(userRepository.findByEmail("jane.doe@example.com")).thenReturn(Optional.of(sampleUser));

        UserResponse response = userService.getUserByEmail("  Jane.Doe@Example.com ");

        assertThat(response).isNotNull();
        assertThat(response.email()).isEqualTo("jane.doe@example.com");
        verify(userRepository).findByEmail("jane.doe@example.com");
    }

    @Test
    @DisplayName("getUserByEmail: throws ResourceNotFoundException when user email does not exist")
    void getUserByEmail_NotFound_ThrowsException() {
        when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUserByEmail("unknown@example.com"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("unknown@example.com");

        verify(userRepository).findByEmail("unknown@example.com");
    }

    @Test
    @DisplayName("updateUser: successfully updates name, phone, and modified_by")
    void updateUser_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("jane.doe@example.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_USER")))
        );

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199");
        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.existsByPhone("+1-555-0199")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.updateUser(1L, updateRequest);

        assertThat(response).isNotNull();
        assertThat(response.name()).isEqualTo("Jane Updated");
        assertThat(response.phone()).isEqualTo("+1-555-0199");
        assertThat(sampleUser.getModifiedBy()).isEqualTo("jane.doe@example.com");
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("updateUser: duplicate phone number throws UserAlreadyExistsException")
    void updateUser_DuplicatePhone_ThrowsConflict() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("jane.doe@example.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_USER")))
        );

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-9999");
        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.existsByPhone("+1-555-9999")).thenReturn(true);

        assertThatThrownBy(() -> userService.updateUser(1L, updateRequest))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessageContaining("+1-555-9999");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: non-admin attempting to change role throws AccessDeniedException")
    void updateUser_NonAdminRoleChange_ThrowsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("jane.doe@example.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_USER")))
        );

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199", Role.ADMIN, null);
        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));

        assertThatThrownBy(() -> userService.updateUser(1L, updateRequest))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Only administrators");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: admin can change user role and status")
    void updateUser_AdminRoleAndStatusChange_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199", Role.ADMIN, UserStatus.INACTIVE);
        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.existsByPhone("+1-555-0199")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.updateUser(1L, updateRequest);

        assertThat(response.role()).isEqualTo(Role.ADMIN);
        assertThat(response.status()).isEqualTo(UserStatus.INACTIVE);
        assertThat(sampleUser.getModifiedBy()).isEqualTo("admin");
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("updateUser: throws ResourceNotFoundException when user does not exist")
    void updateUser_NotFound_ThrowsException() {
        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199");
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateUser(99L, updateRequest))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("deactivateUser: sets status to DELETED and records modified_by")
    void deactivateUser_Success() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        userService.deactivateUser(1L);

        assertThat(sampleUser.getStatus()).isEqualTo(UserStatus.DELETED);
        assertThat(sampleUser.getModifiedBy()).isEqualTo("admin");
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("deactivateUser: throws ResourceNotFoundException when user does not exist")
    void deactivateUser_NotFound_ThrowsException() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.deactivateUser(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("99");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: non-admin attempting to update DELETED user throws AccessDeniedException")
    void updateUser_DeletedUser_NonAdmin_ThrowsAccessDenied() {
        sampleUser.setStatus(UserStatus.DELETED);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("jane.doe@example.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_USER")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("New Name", null);

        assertThatThrownBy(() -> userService.updateUser(1L, updateRequest))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Cannot update a deleted user account");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: admin reactivating DELETED user by setting ACTIVE succeeds")
    void updateUser_DeletedUser_AdminReactivation_Success() {
        sampleUser.setStatus(UserStatus.DELETED);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Reactivated User", null, null, UserStatus.ACTIVE);

        UserResponse response = userService.updateUser(1L, updateRequest);

        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.name()).isEqualTo("Reactivated User");
        assertThat(sampleUser.getModifiedBy()).isEqualTo("admin");
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("deactivateUser: already DELETED user is idempotent and does not re-save")
    void deactivateUser_AlreadyDeleted_Idempotent() {
        sampleUser.setStatus(UserStatus.DELETED);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));

        userService.deactivateUser(1L);

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: demoting the last active admin throws IllegalStateException")
    void updateUser_DemoteLastActiveAdmin_ThrowsIllegalStateException() {
        User adminUser = new User(1L, "Root Admin", "admin@shopverse.com", "+1-555-0100", Role.ADMIN, UserStatus.ACTIVE, "SYSTEM", LocalDateTime.now(), LocalDateTime.now());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)).thenReturn(1L);

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest(null, null, Role.USER, null);

        assertThatThrownBy(() -> userService.updateUser(1L, updateRequest))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot demote the last remaining active administrator");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("updateUser: demoting an admin when multiple active admins exist succeeds")
    void updateUser_DemoteAdminWhenMultipleAdminsExist_Success() {
        User adminUser = new User(1L, "Admin 1", "admin1@shopverse.com", "+1-555-0101", Role.ADMIN, UserStatus.ACTIVE, "SYSTEM", LocalDateTime.now(), LocalDateTime.now());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("superadmin@shopverse.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)).thenReturn(2L);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest(null, null, Role.USER, null);

        UserResponse response = userService.updateUser(1L, updateRequest);

        assertThat(response.role()).isEqualTo(Role.USER);
        verify(userRepository).save(adminUser);
    }

    @Test
    @DisplayName("updateUser: deactivating the last active admin throws IllegalStateException")
    void updateUser_DeactivateLastActiveAdmin_ThrowsIllegalStateException() {
        User adminUser = new User(1L, "Root Admin", "admin@shopverse.com", "+1-555-0100", Role.ADMIN, UserStatus.ACTIVE, "SYSTEM", LocalDateTime.now(), LocalDateTime.now());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)).thenReturn(1L);

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest(null, null, null, UserStatus.INACTIVE);

        assertThatThrownBy(() -> userService.updateUser(1L, updateRequest))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot deactivate the last remaining active administrator");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("deactivateUser: deleting the last active admin throws IllegalStateException")
    void deactivateUser_LastActiveAdmin_ThrowsIllegalStateException() {
        User adminUser = new User(1L, "Root Admin", "admin@shopverse.com", "+1-555-0100", Role.ADMIN, UserStatus.ACTIVE, "SYSTEM", LocalDateTime.now(), LocalDateTime.now());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin@shopverse.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(userRepository.countByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)).thenReturn(1L);

        assertThatThrownBy(() -> userService.deactivateUser(1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Cannot delete or deactivate the last remaining active administrator");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("registerUser: publishes UserRegisteredInternalEvent on successful persistence")
    void registerUser_PublishesInternalEventOnSuccess() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Kafka User",
                "kafka.user@example.com",
                "+1-555-0777",
                "Password123!"
        );

        when(userRepository.existsByEmail("kafka.user@example.com")).thenReturn(false);
        when(userRepository.existsByPhone("+1-555-0777")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("$2a$12$encodedHash");
        when(userRepository.save(any(User.class))).thenReturn(sampleUser);

        userService.registerUser(request);

        ArgumentCaptor<UserRegisteredInternalEvent> eventCaptor = ArgumentCaptor.forClass(UserRegisteredInternalEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        UserRegisteredInternalEvent capturedEvent = eventCaptor.getValue();
        assertThat(capturedEvent.userId()).isEqualTo(1L);
        assertThat(capturedEvent.name()).isEqualTo("Jane Doe");
        assertThat(capturedEvent.email()).isEqualTo("jane.doe@example.com");
    }

    @Test
    @DisplayName("registerUser: does not publish event if registration fails due to duplicate email")
    void registerUser_FailedRegistration_DoesNotPublishEvent() {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Duplicate User",
                "duplicate@example.com",
                "+1-555-0888",
                "Password123!"
        );

        when(userRepository.existsByEmail("duplicate@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(request))
                .isInstanceOf(UserAlreadyExistsException.class);

        verifyNoInteractions(eventPublisher);
        verifyNoInteractions(userOutboxService);
    }

    @Test
    @DisplayName("updateUser: profile updates do not publish UserRegisteredInternalEvent")
    void updateUser_ProfileUpdate_DoesNotPublishEvent() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("jane.doe@example.com", "cred", List.of(new SimpleGrantedAuthority("ROLE_USER")))
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.save(any(User.class))).thenReturn(sampleUser);

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Updated Name", null);
        userService.updateUser(1L, updateRequest);

        verifyNoInteractions(eventPublisher);
        verifyNoInteractions(userOutboxService);
    }
}
