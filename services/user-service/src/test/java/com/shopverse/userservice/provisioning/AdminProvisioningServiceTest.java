package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminProvisioningServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AdminProvisioningService provisioningService;

    @Test
    @DisplayName("provisionInitialAdmin: successfully creates ADMIN when no administrator exists")
    void provisionInitialAdmin_Success() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.findByEmail("admin@shopverse.com")).thenReturn(Optional.empty());
        when(userRepository.existsByPhone("+1-555-0199")).thenReturn(false);
        when(passwordEncoder.encode("AdminPassword123!")).thenReturn("$2a$12$encodedAdminHashValue");

        User savedUser = new User(
                10L,
                "System Admin",
                "admin@shopverse.com",
                "+1-555-0199",
                "$2a$12$encodedAdminHashValue",
                Role.ADMIN,
                UserStatus.ACTIVE,
                "INITIAL-PROVISIONING",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        when(userRepository.save(any(User.class))).thenReturn(savedUser);

        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                "Admin@ShopVerse.com",
                "AdminPassword123!",
                "System Admin",
                "+1-555-0199"
        );

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getUserId()).isEqualTo(10L);
        assertThat(result.getEmail()).isEqualTo("admin@shopverse.com");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User captured = userCaptor.getValue();

        assertThat(captured.getName()).isEqualTo("System Admin");
        assertThat(captured.getEmail()).isEqualTo("admin@shopverse.com");
        assertThat(captured.getPhone()).isEqualTo("+1-555-0199");
        assertThat(captured.getPasswordHash()).isEqualTo("$2a$12$encodedAdminHashValue");
        assertThat(captured.getRole()).isEqualTo(Role.ADMIN);
        assertThat(captured.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(captured.getModifiedBy()).isEqualTo("INITIAL-PROVISIONING");
        assertThat(captured.getCreatedAt()).isNotNull();
        assertThat(captured.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("provisionInitialAdmin: aborts when an administrator already exists in the system")
    void provisionInitialAdmin_Aborts_WhenAdminAlreadyExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                "newadmin@shopverse.com",
                "Password123!",
                "Admin",
                null
        );

        assertThat(result.isAborted()).isTrue();
        assertThat(result.getMessage()).contains("An administrator account already exists in the system");

        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("provisionInitialAdmin: aborts and refuses to silently promote an existing USER account")
    void provisionInitialAdmin_Aborts_WhenEmailAlreadyExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        User existingUser = new User(
                1L,
                "Regular User",
                "existing@example.com",
                "+1-555-0001",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        when(userRepository.findByEmail("existing@example.com")).thenReturn(Optional.of(existingUser));

        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                "existing@example.com",
                "Password123!",
                "Admin Attempt",
                null
        );

        assertThat(result.isAborted()).isTrue();
        assertThat(result.getMessage()).contains("already exists (Role: USER)");
        assertThat(result.getMessage()).contains("will not silently promote");

        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("provisionInitialAdmin: aborts when phone number already exists")
    void provisionInitialAdmin_Aborts_WhenPhoneAlreadyExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(userRepository.findByEmail("admin@shopverse.com")).thenReturn(Optional.empty());
        when(userRepository.existsByPhone("+1-555-9999")).thenReturn(true);

        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                "admin@shopverse.com",
                "Password123!",
                "Admin",
                "+1-555-9999"
        );

        assertThat(result.isAborted()).isTrue();
        assertThat(result.getMessage()).contains("phone number '+1-555-9999' already exists");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("provisionInitialAdmin: fails validation when email is blank or invalid")
    void provisionInitialAdmin_FailsValidation_InvalidEmail() {
        AdminProvisioningResult resultBlank = provisioningService.provisionInitialAdmin(
                "",
                "Password123!",
                "Admin",
                null
        );
        assertThat(resultBlank.isFailed()).isTrue();
        assertThat(resultBlank.getMessage()).contains("email must not be blank");

        AdminProvisioningResult resultInvalid = provisioningService.provisionInitialAdmin(
                "not-an-email",
                "Password123!",
                "Admin",
                null
        );
        assertThat(resultInvalid.isFailed()).isTrue();
        assertThat(resultInvalid.getMessage()).contains("email format is invalid");

        verify(userRepository, never()).existsByRole(any());
    }

    @Test
    @DisplayName("provisionInitialAdmin: fails validation when password is shorter than 8 characters")
    void provisionInitialAdmin_FailsValidation_ShortPassword() {
        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                "admin@shopverse.com",
                "short",
                "Admin",
                null
        );

        assertThat(result.isFailed()).isTrue();
        assertThat(result.getMessage()).contains("at least 8 characters");

        verify(userRepository, never()).existsByRole(any());
    }
}

