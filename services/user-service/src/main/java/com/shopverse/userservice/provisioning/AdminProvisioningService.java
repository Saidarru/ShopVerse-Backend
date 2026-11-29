package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Service providing manual, one-time provisioning of the initial ShopVerse administrator.
 * <p>
 * Enforces strict safety rules:
 * <ul>
 *     <li>Fails if any administrator account already exists.</li>
 *     <li>Fails if the email is already registered (never silently promotes standard USERs).</li>
 *     <li>Fails if the phone is already registered.</li>
 *     <li>Encodes password using the production BCryptPasswordEncoder bean.</li>
 *     <li>Sets server-side audit timestamps, {@link Role#ADMIN}, and {@code modified_by = "INITIAL-PROVISIONING"}.</li>
 * </ul>
 * </p>
 */
@Service
public class AdminProvisioningService {

    private static final Logger log = LoggerFactory.getLogger(AdminProvisioningService.class);
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@(.+)$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminProvisioningService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Executes the one-time initial administrator provisioning.
     *
     * @param email       target administrator email (required)
     * @param rawPassword raw password with minimum 8 characters (required)
     * @param name        full name (optional, defaults to "Administrator")
     * @param phone       phone number (optional)
     * @return outcome detailing success, abortion reason, or validation failure
     */
    @Transactional
    public AdminProvisioningResult provisionInitialAdmin(String email, String rawPassword, String name, String phone) {
        // 1. Validate inputs
        if (email == null || email.isBlank()) {
            return AdminProvisioningResult.failed("Administrator email must not be blank.");
        }
        if (rawPassword == null || rawPassword.isBlank() || rawPassword.length() < 8) {
            return AdminProvisioningResult.failed("Administrator password must be at least 8 characters.");
        }

        String normalizedEmail = email.toLowerCase().trim();
        if (!EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            return AdminProvisioningResult.failed("Administrator email format is invalid.");
        }

        String normalizedPhone = (phone != null && !phone.isBlank()) ? phone.trim() : null;
        String adminName = (name != null && !name.isBlank()) ? name.trim() : "Administrator";

        log.info("Evaluating initial administrator provisioning for email: {}", normalizedEmail);

        // 2. Pre-condition Check: Does an administrator already exist?
        if (userRepository.existsByRole(Role.ADMIN)) {
            String msg = "An administrator account already exists in the system. Initial provisioning is a one-time operation and cannot be re-executed.";
            log.warn("Admin provisioning aborted: {}", msg);
            return AdminProvisioningResult.aborted(msg);
        }

        // 3. Pre-condition Check: Does an account with this email already exist?
        Optional<User> existingUser = userRepository.findByEmail(normalizedEmail);
        if (existingUser.isPresent()) {
            String msg = "A user with email '" + normalizedEmail + "' already exists (Role: " + existingUser.get().getRole() + "). Provisioning will not silently promote an existing user to ADMIN.";
            log.warn("Admin provisioning aborted: {}", msg);
            return AdminProvisioningResult.aborted(msg);
        }

        // 4. Pre-condition Check: Does an account with this phone already exist?
        if (normalizedPhone != null && userRepository.existsByPhone(normalizedPhone)) {
            String msg = "A user with phone number '" + normalizedPhone + "' already exists. Provisioning aborted.";
            log.warn("Admin provisioning aborted: {}", msg);
            return AdminProvisioningResult.aborted(msg);
        }

        // 5. Hash password using the same BCrypt encoder used by User Service
        String passwordHash = passwordEncoder.encode(rawPassword);

        // 6. Create ADMIN user with server-managed fields
        User adminUser = User.createAdmin(
                adminName,
                normalizedEmail,
                normalizedPhone,
                passwordHash,
                "INITIAL-PROVISIONING"
        );

        try {
            User savedAdmin = userRepository.save(adminUser);
            log.info("Successfully provisioned initial administrator: id={}, email={}, role=ADMIN, status=ACTIVE", savedAdmin.getId(), savedAdmin.getEmail());
            return AdminProvisioningResult.success(
                    savedAdmin.getId(),
                    savedAdmin.getEmail(),
                    "Initial administrator provisioned successfully with role ADMIN and status ACTIVE."
            );
        } catch (DataIntegrityViolationException ex) {
            String msg = "Database unique constraint violation during administrator insertion: " + ex.getMessage();
            log.error(msg, ex);
            return AdminProvisioningResult.failed(msg);
        }
    }
}

