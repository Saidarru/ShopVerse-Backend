package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private String obtainAccessToken(String email, String rawPassword) throws Exception {
        LoginRequest loginRequest = new LoginRequest(email, rawPassword);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private User createAdminUser(String email, String rawPassword) {
        User admin = User.createNew("Admin User", email, "+1-555-8888", passwordEncoder.encode(rawPassword), "SYSTEM");
        admin.setRole(Role.ADMIN);
        return userRepository.save(admin);
    }

    @Test
    @DisplayName("End-to-End: Register user, persist to database with all 9 fields, and retrieve")
    void registerAndRetrieveUser_EndToEnd() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Alex Hunter",
                "alex@example.com",
                "+1-555-0199",
                "Password@123"
        );

        // 1. Register User (Public endpoint) returning all 9 fields
        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Alex Hunter"))
                .andExpect(jsonPath("$.email").value("alex@example.com"))
                .andExpect(jsonPath("$.phone").value("+1-555-0199"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("SYSTEM"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        // 2. Retrieve User By ID
        mockMvc.perform(get("/api/v1/users/" + userId)
                        .with(user("alex@example.com").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value("alex@example.com"))
                .andExpect(jsonPath("$.name").value("Alex Hunter"))
                .andExpect(jsonPath("$.phone").value("+1-555-0199"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("SYSTEM"));

        // 3. Retrieve User By Email
        mockMvc.perform(get("/api/v1/users/email/alex@example.com")
                        .with(user("alex@example.com").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alex@example.com"));

        // 4. Duplicate Email Registration returns 409 Conflict
        UserRegistrationRequest duplicateEmail = new UserRegistrationRequest(
                "Different Name",
                "alex@example.com",
                "+1-555-9999",
                "Password@123"
        );
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateEmail)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // 5. Duplicate Phone Registration returns 409 Conflict
        UserRegistrationRequest duplicatePhone = new UserRegistrationRequest(
                "Another User",
                "another@example.com",
                "+1-555-0199",
                "Password@123"
        );
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicatePhone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("Authentication: Protected endpoint succeeds with valid Bearer JWT token")
    void protectedEndpoint_WithValidBearerJwtToken_Returns200OK() throws Exception {
        String rawPassword = "ClaraPassword@123";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Clara Oswald",
                "clara@example.com",
                "+1-555-0200",
                rawPassword
        );
        MvcResult result = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        // Login to get Bearer access token
        String accessToken = obtainAccessToken("clara@example.com", rawPassword);
        assertThat(accessToken).isNotBlank();

        // Access protected endpoint with Bearer token
        mockMvc.perform(get("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value("clara@example.com"));

        // Query by email path with Bearer token
        mockMvc.perform(get("/api/v1/users/email/clara@example.com")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("clara@example.com"));
    }

    @Test
    @DisplayName("Authentication: Protected endpoint returns 401 Unauthorized with invalid Bearer token")
    void protectedEndpoint_WithInvalidPassword_Returns401Unauthorized() throws Exception {
        // 1. Login with invalid password returns 401
        LoginRequest invalidLogin = new LoginRequest("admin@example.com", "wrongPassword!");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidLogin)))
                .andExpect(status().isUnauthorized());

        // 2. Protected endpoint with bogus token returns 401
        mockMvc.perform(get("/api/v1/users/1")
                        .header("Authorization", "Bearer invalid.bogus.jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Authentication: Protected endpoint returns 401 Unauthorized with unknown user")
    void protectedEndpoint_WithUnknownUser_Returns401Unauthorized() throws Exception {
        LoginRequest unknownUser = new LoginRequest("unknown@example.com", "anyPassword@123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unknownUser)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Authentication: Protected endpoint returns 401 Unauthorized when unauthenticated")
    void protectedEndpoint_Unauthenticated_Returns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Public Endpoint: /actuator/health is accessible without authentication")
    void actuatorHealth_IsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").exists());
    }

    @Test
    @DisplayName("Public Endpoint: /v3/api-docs is accessible without authentication")
    void apiDocs_IsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists());
    }

    @Test
    @DisplayName("End-to-End: Update user profile fields with authentication and verify database persistence")
    void updateUser_EndToEnd() throws Exception {
        String rawPassword = "DonnaPassword@123";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Donna Noble",
                "donna@example.com",
                "+44-20-7946-0000",
                rawPassword
        );
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        String accessToken = obtainAccessToken("donna@example.com", rawPassword);

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest(
                "Donna Noble-Temple",
                "+44-20-7946-0912"
        );

        mockMvc.perform(put("/api/v1/users/" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest))
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.name").value("Donna Noble-Temple"))
                .andExpect(jsonPath("$.phone").value("+44-20-7946-0912"))
                .andExpect(jsonPath("$.modifiedBy").value("donna@example.com"));

        // Verify entity state directly in database repository
        var userInDb = userRepository.findById(userId);
        assertThat(userInDb).isPresent();
        assertThat(userInDb.get().getName()).isEqualTo("Donna Noble-Temple");
        assertThat(userInDb.get().getPhone()).isEqualTo("+44-20-7946-0912");
        assertThat(userInDb.get().getModifiedBy()).isEqualTo("donna@example.com");
    }

    @Test
    @DisplayName("End-to-End: Non-admin user cannot modify role to ADMIN (403 Forbidden)")
    void updateUser_NonAdminRoleChange_Returns403Forbidden() throws Exception {
        String rawPassword = "RoryPassword@123";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Rory Williams",
                "rory@example.com",
                "+44-20-7946-0111",
                rawPassword
        );
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        String userToken = obtainAccessToken("rory@example.com", rawPassword);

        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest(
                "Rory Williams",
                null,
                Role.ADMIN,
                null
        );

        mockMvc.perform(put("/api/v1/users/" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest))
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("End-to-End: Admin can deactivate user (204 No Content), but non-admin is rejected (403 Forbidden)")
    void deactivateUser_EndToEnd_AdminVsCustomerRbac() throws Exception {
        String customerPassword = "MarthaPassword@123";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Martha Jones",
                "martha@example.com",
                "+44-20-7946-0222",
                customerPassword
        );
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        String userToken = obtainAccessToken("martha@example.com", customerPassword);

        // 1. Standard customer attempts DELETE -> 403 Forbidden
        mockMvc.perform(delete("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // 2. Admin executes DELETE -> 204 No Content
        String adminPassword = "AdminSecretPassword@123";
        createAdminUser("admin@shopverse.com", adminPassword);
        String adminToken = obtainAccessToken("admin@shopverse.com", adminPassword);

        mockMvc.perform(delete("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // 3. Verify user status is now DELETED in database
        var deactivatedUser = userRepository.findById(userId);
        assertThat(deactivatedUser).isPresent();
        assertThat(deactivatedUser.get().getStatus()).isEqualTo(UserStatus.DELETED);
        assertThat(deactivatedUser.get().getModifiedBy()).isEqualTo("admin@shopverse.com");

        // 4. Attempting to update a DELETED user as standard user returns 403 Forbidden
        UserProfileUpdateRequest updateDeletedRequest = new UserProfileUpdateRequest("Attempt Update", "+1-555-9999");
        mockMvc.perform(put("/api/v1/users/" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateDeletedRequest))
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("End-to-End: PATCH /api/v1/users/{id} updates permitted profile fields")
    void patchUser_EndToEnd_PermittedFieldsUpdated() throws Exception {
        String rawPassword = "JackPassword@123";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jack Harkness",
                "jack@example.com",
                "+44-20-7946-0333",
                rawPassword
        );
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        String userToken = obtainAccessToken("jack@example.com", rawPassword);

        UserProfileUpdateRequest patchRequest = new UserProfileUpdateRequest(
                "Captain Jack Harkness",
                "+44-20-7946-0444"
        );

        mockMvc.perform(patch("/api/v1/users/" + userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(patchRequest))
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.name").value("Captain Jack Harkness"))
                .andExpect(jsonPath("$.phone").value("+44-20-7946-0444"))
                .andExpect(jsonPath("$.email").value("jack@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("jack@example.com"));
    }

    @Test
    @DisplayName("End-to-End: Password Hashing & Database Authentication with raw password verification")
    void registeredUser_PasswordHashingAndAuthentication_EndToEnd() throws Exception {
        String rawPassword = "SuperSecretPassword@2026";
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Sarah Jane Smith",
                "sarah.jane@example.com",
                "+44-20-7946-0888",
                rawPassword
        );

        // 1. Register User: Verify password and hash are NEVER returned in API response
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("sarah.jane@example.com"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        // 2. Direct Database Inspection: Verify password is stored ONLY as BCrypt hash
        var dbUser = userRepository.findById(userId);
        assertThat(dbUser).isPresent();
        assertThat(dbUser.get().getPasswordHash())
                .isNotNull()
                .isNotEqualTo(rawPassword)
                .startsWith("$2a$");

        // 3. Authentication: Succeeds via /api/v1/auth/login with correct email and raw password
        String accessToken = obtainAccessToken("sarah.jane@example.com", rawPassword);
        assertThat(accessToken).isNotBlank();

        mockMvc.perform(get("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value("sarah.jane@example.com"));

        // 4. Authentication: Fails with incorrect password (401 Unauthorized)
        LoginRequest wrongLogin = new LoginRequest("sarah.jane@example.com", "WrongPassword!");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongLogin)))
                .andExpect(status().isUnauthorized());

        // 5. Lifecycle Status Check: When user is DELETED, authentication is rejected (403 Forbidden)
        String adminPassword = "AdminPassword@2026";
        createAdminUser("admin@deactivate.com", adminPassword);
        String adminToken = obtainAccessToken("admin@deactivate.com", adminPassword);

        mockMvc.perform(delete("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        LoginRequest deletedUserLogin = new LoginRequest("sarah.jane@example.com", rawPassword);
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deletedUserLogin)))
                .andExpect(status().isForbidden());
    }
}
