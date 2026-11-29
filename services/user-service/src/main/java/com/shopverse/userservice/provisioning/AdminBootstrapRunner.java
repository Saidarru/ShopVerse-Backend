package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Startup runner responsible for one-time automated initial administrator bootstrapping.
 * <p>
 * Configuration properties:
 * <ul>
 *     <li>{@code app.bootstrap-admin.enabled} (default: {@code false})</li>
 *     <li>{@code app.bootstrap-admin.email} (required if enabled)</li>
 *     <li>{@code app.bootstrap-admin.password} (required if enabled, min 8 characters)</li>
 *     <li>{@code app.bootstrap-admin.name} (optional, default: "Administrator")</li>
 *     <li>{@code app.bootstrap-admin.phone} (optional)</li>
 * </ul>
 * </p>
 * <p>
 * Idempotency & Safety:
 * <ul>
 *     <li>When disabled, does nothing and exits immediately.</li>
 *     <li>If an administrator already exists in the database, skips provisioning gracefully without error or duplication.</li>
 *     <li>Fails safely without printing passwords to logs if required bootstrap credentials are missing or invalid.</li>
 *     <li>Never silently promotes existing standard USER accounts.</li>
 * </ul>
 * </p>
 */
@Component
@Order(10)
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@(.+)$");

    private final boolean enabled;
    private final String email;
    private final String password;
    private final String name;
    private final String phone;
    private final AdminProvisioningService adminProvisioningService;
    private final UserRepository userRepository;

    public AdminBootstrapRunner(
            @Value("${app.bootstrap-admin.enabled:false}") boolean enabled,
            @Value("${app.bootstrap-admin.email:}") String email,
            @Value("${app.bootstrap-admin.password:}") String password,
            @Value("${app.bootstrap-admin.name:Administrator}") String name,
            @Value("${app.bootstrap-admin.phone:}") String phone,
            AdminProvisioningService adminProvisioningService,
            UserRepository userRepository) {
        this.enabled = enabled;
        this.email = email;
        this.password = password;
        this.name = name;
        this.phone = phone;
        this.adminProvisioningService = adminProvisioningService;
        this.userRepository = userRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.debug("Initial admin bootstrap is disabled (app.bootstrap-admin.enabled=false).");
            return;
        }

        log.info("Initial admin bootstrap is enabled. Validating bootstrap configuration...");

        if (email == null || email.isBlank()) {
            throw new IllegalStateException("Admin bootstrap is enabled, but 'app.bootstrap-admin.email' is not configured.");
        }

        if (password == null || password.isBlank()) {
            throw new IllegalStateException("Admin bootstrap is enabled, but 'app.bootstrap-admin.password' is not configured.");
        }

        String normalizedEmail = email.toLowerCase().trim();
        if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            throw new IllegalStateException("Admin bootstrap email format is invalid.");
        }

        if (password.length() < 8) {
            throw new IllegalStateException("Admin bootstrap password must be at least 8 characters.");
        }

        // Idempotency check: if an administrator already exists, do not fail startup and do not create duplicate
        if (userRepository.existsByRole(Role.ADMIN)) {
            log.info("Admin bootstrap skipped: an administrator account already exists in the system.");
            return;
        }

        AdminProvisioningResult result = adminProvisioningService.provisionInitialAdmin(
                normalizedEmail,
                password,
                (name != null && !name.isBlank()) ? name.trim() : "Administrator",
                (phone != null && !phone.isBlank()) ? phone.trim() : null
        );

        if (result.getStatus() == AdminProvisioningResult.Status.SUCCESS) {
            log.info("Initial admin bootstrap succeeded: id={}, email={}", result.getUserId(), result.getEmail());
        } else if (result.getStatus() == AdminProvisioningResult.Status.ABORTED) {
            log.warn("Initial admin bootstrap aborted: {}", result.getMessage());
            throw new IllegalStateException("Initial admin bootstrap aborted: " + result.getMessage());
        } else {
            log.error("Initial admin bootstrap failed: {}", result.getMessage());
            throw new IllegalStateException("Initial admin bootstrap failed: " + result.getMessage());
        }
    }

    public boolean isEnabled() {
        return enabled;
    }
}
