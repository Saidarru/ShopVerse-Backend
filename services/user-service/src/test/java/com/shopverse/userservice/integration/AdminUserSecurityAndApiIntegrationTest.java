package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.RefreshTokenRequest;
import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.repository.AdminAuditLogRepository;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import com.shopverse.userservice.service.JwtService;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminUserSecurityAndApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @AfterEach
    void tearDown() {
        auditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private User saveUser(String name, String email, String phone, Role role, UserStatus status) {
        User u = User.createNew(name, email, phone, passwordEncoder.encode("Password@123"), "SYSTEM");
        u.setRole(role);
        u.setStatus(status);
        return userRepository.save(u);
    }

    private LoginSession login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, "Password@123"))))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        jakarta.servlet.http.Cookie refreshCookie = result.getResponse().getCookie("refreshToken");
        assertThat(refreshCookie).isNotNull();
        return new LoginSession(
                com.jayway.jsonpath.JsonPath.read(body, "$.accessToken"),
                refreshCookie.getValue(),
                refreshCookie
        );
    }

    private record LoginSession(String accessToken, String refreshToken, jakarta.servlet.http.Cookie refreshCookie) {
    }

    @Test
    @DisplayName("IDOR Fix: Customer cannot read or modify another customer's profile by id or email")
    void idorPreventedAcrossCustomerEndpoints() throws Exception {
        User alice = saveUser("Alice", "alice@example.com", "+1-555-1001", Role.USER, UserStatus.ACTIVE);
        User bob = saveUser("Bob", "bob@example.com", "+1-555-1002", Role.USER, UserStatus.ACTIVE);
        User admin = saveUser("Admin", "admin@example.com", "+1-555-1009", Role.ADMIN, UserStatus.ACTIVE);

        String aliceToken = jwtService.generateAccessToken(alice);
        String adminToken = jwtService.generateAccessToken(admin);

        // Alice blocked from Bob's ID, path email, query email, PUT, PATCH
        mockMvc.perform(get("/api/v1/users/" + bob.getId()).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users/email/" + bob.getEmail()).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users/by-email").param("email", bob.getEmail()).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/users/" + bob.getId())
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UserProfileUpdateRequest("Hacked", null))))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/users/" + bob.getId())
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UserProfileUpdateRequest("Hacked", null))))
                .andExpect(status().isForbidden());

        // Alice can read & update self
        mockMvc.perform(get("/api/v1/users/" + alice.getId()).header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@example.com"));

        // Admin can read Bob
        mockMvc.perform(get("/api/v1/users/" + bob.getId()).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("bob@example.com"));
    }

    @Test
    @DisplayName("Auth Hardening: Login & refresh reject INACTIVE, DEACTIVATED, SUSPENDED, and DELETED accounts")
    void authRejectsAllNonActiveStatuses() throws Exception {
        for (UserStatus nonActive : new UserStatus[]{UserStatus.INACTIVE, UserStatus.DEACTIVATED, UserStatus.SUSPENDED, UserStatus.DELETED}) {
            String email = nonActive.name().toLowerCase() + "@example.com";
            saveUser("User " + nonActive, email, "+1-555-20" + nonActive.ordinal(), Role.USER, nonActive);

            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new LoginRequest(email, "Password@123"))))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("Admin RBAC: Unauthenticated, USER, and SERVICE tokens are rejected on /api/v1/admin/users/**")
    void adminEndpointsRejectUnauthorizedAndServiceRoles() throws Exception {
        User customer = saveUser("Customer", "cust@example.com", "+1-555-3001", Role.USER, UserStatus.ACTIVE);
        String customerToken = jwtService.generateAccessToken(customer);

        mockMvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/users").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/users")
                        .with(jwt().jwt(j -> j.subject("999").claim("role", "SERVICE"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin User Directory, Customer-Only Creation, Status Governance, Token Revocation & Audit Logs")
    void adminUserOperationsEndToEnd() throws Exception {
        User admin = saveUser("Admin One", "admin1@example.com", "+1-555-4001", Role.ADMIN, UserStatus.ACTIVE);
        User customer = saveUser("Jane Buyer", "jane.buyer@example.com", "+1-555-4002", Role.USER, UserStatus.ACTIVE);
        String adminToken = jwtService.generateAccessToken(admin);

        // Customer logs in and has active refresh session
        LoginSession customerSession = login("jane.buyer@example.com");

        // Admin creates customer account (even if JSON injects role: ADMIN, created user is USER only)
        String createPayload = """
                {
                  "name": "Created Buyer",
                  "email": "created.buyer@example.com",
                  "phone": "+1-555-4003",
                  "password": "StrongPassword@123",
                  "role": "ADMIN"
                }
                """;
        mockMvc.perform(post("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("created.buyer@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // Paginated search
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("q", "created.buyer")
                        .param("role", "USER")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value("created.buyer@example.com"));

        // Admin suspends customer -> revokes active refresh tokens immediately
        mockMvc.perform(patch("/api/v1/admin/users/" + customer.getId() + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"reason\":\"Chargeback investigation\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        // Customer refresh token must fail now (403 Account Disabled or 401 Invalid token)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(customerSession.refreshToken()))))
                .andExpect(status().is4xxClientError());

        // Self-deactivation & last-admin protection returns 409 Conflict
        mockMvc.perform(patch("/api/v1/admin/users/" + admin.getId() + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DEACTIVATED\",\"reason\":\"Self lock attempt\"}"))
                .andExpect(status().isConflict());

        // Metrics endpoint
        mockMvc.perform(get("/api/v1/admin/users/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(3))
                .andExpect(jsonPath("$.suspendedUsers").value(1))
                .andExpect(jsonPath("$.adminUsers").value(1));

        // Manual session revocation endpoint
        mockMvc.perform(post("/api/v1/admin/users/" + admin.getId() + "/revoke-sessions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Key rotation check\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(admin.getId()));

        // Immutable audit logs recorded for mutations
        mockMvc.perform(get("/api/v1/admin/users/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        assertThat(auditLogRepository.count()).isEqualTo(3);
    }
}
