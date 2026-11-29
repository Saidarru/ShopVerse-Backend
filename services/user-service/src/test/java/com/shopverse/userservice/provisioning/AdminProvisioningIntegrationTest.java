package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.service.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AdminProvisioningIntegrationTest {

    @Autowired
    private AdminProvisioningService provisioningService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AuthService authService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Integration: End-to-end admin provisioning, password verification, login, and idempotency guard")
    void endToEndAdminProvisioningAndAuthentication() {
        String adminEmail = "superadmin@shopverse.com";
        String adminPassword = "SuperAdminSecretKey123!";
        String adminName = "Platform Administrator";
        String adminPhone = "+1-555-7788";

        // 1. Initial State: No administrator in DB
        assertThat(userRepository.existsByRole(Role.ADMIN)).isFalse();

        // 2. Execute Provisioning
        AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                adminEmail,
                adminPassword,
                adminName,
                adminPhone
        );

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getUserId()).isNotNull();
        assertThat(result.getEmail()).isEqualTo(adminEmail);

        // 3. Verify Database Record
        Optional<User> foundOpt = userRepository.findByEmail(adminEmail);
        assertThat(foundOpt).isPresent();
        User adminUser = foundOpt.get();

        assertThat(adminUser.getName()).isEqualTo(adminName);
        assertThat(adminUser.getPhone()).isEqualTo(adminPhone);
        assertThat(adminUser.getRole()).isEqualTo(Role.ADMIN);
        assertThat(adminUser.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(adminUser.getModifiedBy()).isEqualTo("INITIAL-PROVISIONING");
        assertThat(adminUser.getCreatedAt()).isNotNull();
        assertThat(adminUser.getUpdatedAt()).isNotNull();

        // 4. Verify BCrypt Password Hashing (strength 12)
        assertThat(adminUser.getPasswordHash()).startsWith("$2a$12$");
        assertThat(passwordEncoder.matches(adminPassword, adminUser.getPasswordHash())).isTrue();
        assertThat(passwordEncoder.matches("WrongPassword!", adminUser.getPasswordHash())).isFalse();

        // 5. Verify Authentication & Token Issuance
        AuthResponse authResponse = authService.login(new LoginRequest(adminEmail, adminPassword));
        assertThat(authResponse).isNotNull();
        assertThat(authResponse.accessToken()).isNotBlank();
        assertThat(authResponse.user().role()).isEqualTo(Role.ADMIN);
        assertThat(authResponse.user().email()).isEqualTo(adminEmail);

        // 6. Verify Idempotency Guard (Second provisioning attempt must be aborted)
        AdminProvisioningResult secondAttempt = provisioningService.provisionInitialAdmin(
                "anotheradmin@shopverse.com",
                "AnotherPassword123!",
                "Another Admin",
                null
        );

        assertThat(secondAttempt.isAborted()).isTrue();
        assertThat(secondAttempt.getMessage()).contains("An administrator account already exists");

        // Verify no second user was created
        assertThat(userRepository.count()).isEqualTo(1);
    }
}

