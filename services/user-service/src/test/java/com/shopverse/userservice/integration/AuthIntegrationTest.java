package com.shopverse.userservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.RefreshTokenRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.entity.RefreshToken;
import com.shopverse.userservice.repository.RefreshTokenRepository;
import com.shopverse.userservice.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void tearDown() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("End-to-End: Complete Auth Lifecycle — Registration, Login, Protected Resource Access, Token Rotation, Reuse Detection, and Logout")
    void authLifecycle_EndToEnd() throws Exception {
        String rawPassword = "SecurePassword@2026";
        UserRegistrationRequest registerReq = new UserRegistrationRequest(
                "Rose Tyler",
                "rose.tyler@example.com",
                "+44-20-7946-0555",
                rawPassword
        );

        // 1. Register User
        MvcResult regResult = mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerReq)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(regResult.getResponse().getContentAsString(), "$.id");
        Long userId = idNumber.longValue();

        // 2. Login: Receive JWT Access Token and HttpOnly Refresh Cookie
        LoginRequest loginReq = new LoginRequest("rose.tyler@example.com", rawPassword);
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.user.id").value(userId))
                .andExpect(jsonPath("$.user.email").value("rose.tyler@example.com"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andReturn();

        String initialAccessToken = com.jayway.jsonpath.JsonPath.read(loginResult.getResponse().getContentAsString(), "$.accessToken");
        String initialRefreshToken = loginResult.getResponse().getCookie("refreshToken").getValue();

        // 3. Access Protected Resource with Bearer Token
        mockMvc.perform(get("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + initialAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.name").value("Rose Tyler"));

        // 4. Token Refresh: Rotate Refresh Token and get New Access Token
        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", initialRefreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String rotatedAccessToken = com.jayway.jsonpath.JsonPath.read(refreshResult.getResponse().getContentAsString(), "$.accessToken");
        String rotatedRefreshToken = refreshResult.getResponse().getCookie("refreshToken").getValue();

        assertThat(rotatedRefreshToken).isNotEqualTo(initialRefreshToken);

        // 5. Use Rotated Access Token to Access Protected Resource
        mockMvc.perform(get("/api/v1/users/" + userId)
                        .header("Authorization", "Bearer " + rotatedAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId));

        // 6. Token Reuse Detection: Present the OLD (rotated) token beyond grace window
        // Simulate passage of time beyond the parallel refresh grace window (5 seconds) via direct JDBC timestamp update
        jdbcTemplate.update("UPDATE refresh_tokens SET updated_at = ? WHERE user_id = ? AND revoked = true",
                java.sql.Timestamp.valueOf(LocalDateTime.now().minusSeconds(10)), userId);

        // Should trigger compromise detection, revoking all sessions for user
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", initialRefreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token was already revoked. Potential token theft detected. All sessions terminated."));

        // 7. Verify that even the previously valid rotatedRefreshToken is now revoked due to reuse detection
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", rotatedRefreshToken)))
                .andExpect(status().isUnauthorized());

        // 8. Log back in cleanly
        MvcResult secondLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String freshRefreshToken = secondLogin.getResponse().getCookie("refreshToken").getValue();

        // 9. Logout: Revokes session and clears cookie
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(freshRefreshToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out successfully"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE));

        // 10. Attempting refresh after logout fails
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", freshRefreshToken)))
                .andExpect(status().isUnauthorized());
    }

    private String[] registerAndLogin(String name, String email, String password) throws Exception {
        UserRegistrationRequest registerReq = new UserRegistrationRequest(name, email, "+1-555-0199", password);
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerReq)))
                .andExpect(status().isCreated());

        LoginRequest loginReq = new LoginRequest(email, password);
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String accessToken = com.jayway.jsonpath.JsonPath.read(loginResult.getResponse().getContentAsString(), "$.accessToken");
        String refreshToken = loginResult.getResponse().getCookie("refreshToken").getValue();
        return new String[]{accessToken, refreshToken};
    }

    @Test
    @DisplayName("HTTP Verification 1: First refresh returns HTTP 200 with new token pair and Set-Cookie")
    void http_FirstRefresh_Returns200WithNewTokenPairAndSetCookie() throws Exception {
        String[] tokens = registerAndLogin("HTTP User 1", "http1@example.com", "Password@123");

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", tokens[1])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("refreshToken=")))
                .andReturn();

        String newRefreshToken = refreshResult.getResponse().getCookie("refreshToken").getValue();
        assertThat(newRefreshToken).isNotEqualTo(tokens[1]);
    }

    @Test
    @DisplayName("HTTP Verification 2: Duplicate refresh returns HTTP 401 InvalidTokenException and NO new refresh token issued")
    void http_DuplicateRefresh_Returns401AndNoNewTokenIssued() throws Exception {
        String[] tokens = registerAndLogin("HTTP User 2", "http2@example.com", "Password@123");

        // First refresh succeeds and rotates token
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", tokens[1])))
                .andExpect(status().isOk());

        int countAfterFirstRefresh = refreshTokenRepository.findAll().size();

        // Immediate duplicate refresh with original token
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", tokens[1])))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token has already been rotated. Please use the newly issued token."));

        // Invariant: NO new refresh token was minted or saved for the duplicate request!
        int countAfterDuplicate = refreshTokenRepository.findAll().size();
        assertThat(countAfterDuplicate).isEqualTo(countAfterFirstRefresh);
    }

    @Test
    @DisplayName("HTTP Verification 3: Unauthenticated POST /api/v1/auth/logout-all returns HTTP 401 Unauthorized")
    void http_UnauthenticatedLogoutAll_Returns401Unauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout-all"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("HTTP Verification 4: Authenticated POST /api/v1/auth/logout-all returns HTTP 200 OK and clears refresh cookie (Max-Age=0)")
    void http_AuthenticatedLogoutAll_Returns200AndClearsCookie() throws Exception {
        String[] tokens = registerAndLogin("HTTP User 4", "http4@example.com", "Password@123");

        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header("Authorization", "Bearer " + tokens[0]))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out from all devices successfully"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        // Invariant: All refresh tokens for this user are now revoked
        List<RefreshToken> sessions = refreshTokenRepository.findAll();
        assertThat(sessions).isNotEmpty().allMatch(RefreshToken::isRevoked);

        // Subsequent refresh fails with 401
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", tokens[1])))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("HTTP Verification 5: Single-session POST /api/v1/auth/logout revokes target token while other device sessions remain active")
    void http_SingleSessionLogout_RevokesOnlyTargetSession() throws Exception {
        UserRegistrationRequest registerReq = new UserRegistrationRequest("HTTP User 5", "http5@example.com", "+1-555-0155", "Password@123");
        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerReq)))
                .andExpect(status().isCreated());

        LoginRequest loginReq = new LoginRequest("http5@example.com", "Password@123");

        // Device 1 login
        MvcResult dev1Result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();
        String dev1RefreshToken = dev1Result.getResponse().getCookie("refreshToken").getValue();

        // Device 2 login
        MvcResult dev2Result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();
        String dev2RefreshToken = dev2Result.getResponse().getCookie("refreshToken").getValue();

        assertThat(dev1RefreshToken).isNotEqualTo(dev2RefreshToken);

        // Logout only Device 1
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(dev1RefreshToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out successfully"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        // Invariant: Device 1 refresh fails (revoked)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", dev1RefreshToken)))
                .andExpect(status().isUnauthorized());

        // Invariant: Device 2 refresh still succeeds (remains active!)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", dev2RefreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }
}

