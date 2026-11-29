package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private AdminProvisioningService adminProvisioningService;

    @Mock
    private UserRepository userRepository;

    @Test
    @DisplayName("run: when bootstrap disabled, does not invoke provisioning or query database")
    void run_WhenDisabled_DoesNothing() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                false,
                "admin@shopverse.com",
                "SecretAdmin123!",
                "Administrator",
                "+1-555-0100",
                adminProvisioningService,
                userRepository
        );

        assertThat(runner.isEnabled()).isFalse();
        runner.run(new DefaultApplicationArguments());

        verifyNoInteractions(adminProvisioningService);
        verifyNoInteractions(userRepository);
    }

    @Test
    @DisplayName("run: when bootstrap enabled and no admin exists, invokes provisioning successfully")
    void run_WhenEnabledAndNoAdminExists_InvokesProvisioningSuccessfully() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "SecretAdmin123!",
                "Administrator",
                "+1-555-0100",
                adminProvisioningService,
                userRepository
        );

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(adminProvisioningService.provisionInitialAdmin("admin@shopverse.com", "SecretAdmin123!", "Administrator", "+1-555-0100"))
                .thenReturn(AdminProvisioningResult.success(1L, "admin@shopverse.com", "Success"));

        assertThatCode(() -> runner.run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();

        verify(userRepository).existsByRole(Role.ADMIN);
        verify(adminProvisioningService).provisionInitialAdmin("admin@shopverse.com", "SecretAdmin123!", "Administrator", "+1-555-0100");
    }

    @Test
    @DisplayName("run: when bootstrap enabled but admin already exists, skips gracefully and idempotently")
    void run_WhenEnabledAndAdminAlreadyExists_SkipsGracefully() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "SecretAdmin123!",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        assertThatCode(() -> runner.run(new DefaultApplicationArguments()))
                .doesNotThrowAnyException();

        verify(userRepository).existsByRole(Role.ADMIN);
        verifyNoInteractions(adminProvisioningService);
    }

    @Test
    @DisplayName("run: when bootstrap enabled but email is missing, throws IllegalStateException")
    void run_WhenEnabledAndEmailMissing_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "   ",
                "SecretAdmin123!",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.bootstrap-admin.email");

        verifyNoInteractions(adminProvisioningService);
    }

    @Test
    @DisplayName("run: when bootstrap enabled but password is missing, throws IllegalStateException")
    void run_WhenEnabledAndPasswordMissing_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.bootstrap-admin.password");

        verifyNoInteractions(adminProvisioningService);
    }

    @Test
    @DisplayName("run: when bootstrap enabled but password is too short, throws IllegalStateException")
    void run_WhenEnabledAndPasswordTooShort_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "short",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 8 characters");

        verifyNoInteractions(adminProvisioningService);
    }

    @Test
    @DisplayName("run: when bootstrap enabled but email format is invalid, throws IllegalStateException")
    void run_WhenEnabledAndEmailInvalid_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "invalid-email-string",
                "SecretAdmin123!",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("email format is invalid");

        verifyNoInteractions(adminProvisioningService);
    }

    @Test
    @DisplayName("run: when provisioning returns ABORTED, throws IllegalStateException")
    void run_WhenProvisioningAborted_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "SecretAdmin123!",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(adminProvisioningService.provisionInitialAdmin(anyString(), anyString(), anyString(), any()))
                .thenReturn(AdminProvisioningResult.aborted("User already exists with this email"));

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Initial admin bootstrap aborted");
    }

    @Test
    @DisplayName("run: when provisioning returns FAILED, throws IllegalStateException")
    void run_WhenProvisioningFailed_ThrowsIllegalStateException() {
        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                true,
                "admin@shopverse.com",
                "SecretAdmin123!",
                "Administrator",
                null,
                adminProvisioningService,
                userRepository
        );

        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        when(adminProvisioningService.provisionInitialAdmin(anyString(), anyString(), anyString(), any()))
                .thenReturn(AdminProvisioningResult.failed("Database constraint error"));

        assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Initial admin bootstrap failed");
    }
}

