package com.shopverse.userservice.provisioning;

import com.shopverse.userservice.UserServiceApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Manually executed, one-time command-line entry point to provision the initial ShopVerse ADMIN account.
 * <p>
 * Reads configuration from environment variables:
 * <ul>
 *     <li>{@code ADMIN_EMAIL} or {@code SHOPVERSE_ADMIN_EMAIL} (required)</li>
 *     <li>{@code ADMIN_PASSWORD} or {@code SHOPVERSE_ADMIN_PASSWORD} (required, min 8 chars)</li>
 *     <li>{@code ADMIN_NAME} or {@code SHOPVERSE_ADMIN_NAME} (optional)</li>
 *     <li>{@code ADMIN_PHONE} or {@code SHOPVERSE_ADMIN_PHONE} (optional)</li>
 * </ul>
 * </p>
 * <p>
 * Boots the User Service Spring context in non-web mode (no Tomcat port binding, no Eureka registration),
 * executes the validation and insertion, outputs the result, and terminates.
 * </p>
 */
public class InitialAdminProvisioningCommand {

    private static final Logger log = LoggerFactory.getLogger(InitialAdminProvisioningCommand.class);

    public static void main(String[] args) {
        int exitCode = execute(args);
        System.exit(exitCode);
    }

    /**
     * Executes the provisioning command, returning the process exit code.
     *
     * @param args optional command-line arguments
     * @return 0 on success, 1 on invalid environment configuration, 2 on aborted/precondition failure, 3 on insertion failure
     */
    public static int execute(String[] args) {
        String adminEmail = resolveEnv("ADMIN_EMAIL", "SHOPVERSE_ADMIN_EMAIL");
        String adminPassword = resolveEnv("ADMIN_PASSWORD", "SHOPVERSE_ADMIN_PASSWORD");
        String adminName = resolveEnv("ADMIN_NAME", "SHOPVERSE_ADMIN_NAME");
        String adminPhone = resolveEnv("ADMIN_PHONE", "SHOPVERSE_ADMIN_PHONE");

        if (adminEmail == null || adminEmail.isBlank()) {
            System.err.println("[ERROR] Required environment variable ADMIN_EMAIL (or SHOPVERSE_ADMIN_EMAIL) is not set.");
            return 1;
        }

        if (adminPassword == null || adminPassword.isBlank()) {
            System.err.println("[ERROR] Required environment variable ADMIN_PASSWORD (or SHOPVERSE_ADMIN_PASSWORD) is not set.");
            return 1;
        }

        if (adminPassword.length() < 8) {
            System.err.println("[ERROR] Provided admin password does not meet the minimum length requirement (8 characters).");
            return 1;
        }

        System.out.println("==================================================================");
        System.out.println(" ShopVerse — Initial Administrator Provisioning");
        System.out.println(" Target Email: " + adminEmail.trim().toLowerCase());
        System.out.println("==================================================================");

        ConfigurableApplicationContext context = null;
        try {
            context = new SpringApplicationBuilder(UserServiceApplication.class)
                    .web(WebApplicationType.NONE)
                    .bannerMode(Banner.Mode.OFF)
                    .properties(
                            "eureka.client.enabled=false",
                            "spring.main.lazy-initialization=false"
                    )
                    .run(args != null ? args : new String[0]);

            AdminProvisioningService provisioningService = context.getBean(AdminProvisioningService.class);
            AdminProvisioningResult result = provisioningService.provisionInitialAdmin(
                    adminEmail,
                    adminPassword,
                    adminName,
                    adminPhone
            );

            if (result.isSuccess()) {
                System.out.println("[SUCCESS] " + result.getMessage());
                System.out.println("[SUCCESS] Admin User ID : " + result.getUserId());
                System.out.println("[SUCCESS] Admin Email   : " + result.getEmail());
                System.out.println("==================================================================");
                return 0;
            } else if (result.isAborted()) {
                System.err.println("[ABORTED] " + result.getMessage());
                System.out.println("==================================================================");
                return 2;
            } else {
                System.err.println("[FAILED] " + result.getMessage());
                System.out.println("==================================================================");
                return 3;
            }
        } catch (Exception ex) {
            System.err.println("[FATAL] Provisioning execution failed: " + ex.getMessage());
            log.error("Fatal exception during admin provisioning execution", ex);
            return 4;
        } finally {
            if (context != null && context.isActive()) {
                context.close();
            }
        }
    }

    private static String resolveEnv(String primary, String secondary) {
        String val = System.getenv(primary);
        if (val == null || val.isBlank()) {
            val = System.getenv(secondary);
        }
        return val;
    }
}

