package com.shopverse.userservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.SecurityConfig;
import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;
import com.shopverse.userservice.dto.RefreshTokenRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.GlobalExceptionHandler;
import com.shopverse.userservice.exception.InvalidTokenException;
import com.shopverse.userservice.service.AuthService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private AuthService authService;

    private UserResponse createMockUserResponse() {
        return new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.of(2026, 10, 19, 10, 0),
                LocalDateTime.of(2026, 10, 19, 10, 0)
        );
    }

    @Test
    @DisplayName("POST /api/v1/auth/login: 200 OK with JWT accessToken, refresh cookie, and user response")
    void login_ValidCredentials_Returns200AndSetsCookie() throws Exception {
        LoginRequest request = new LoginRequest("jane.doe@example.com", "Password@123");
        AuthResponse response = new AuthResponse(
                "mock.jwt.token",
                "Bearer",
                900L,
                "mock-refresh-token-12345",
                createMockUserResponse()
        );

        when(authService.login(any(LoginRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("mock.jwt.token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.user.email").value("jane.doe@example.com"))
                .andExpect(jsonPath("$.user.name").value("Jane Doe"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andExpect(cookie().value("refreshToken", "mock-refresh-token-12345"))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().path("refreshToken", "/api/v1/auth"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login: 401 Unauthorized when password does not match")
    void login_InvalidCredentials_Returns401Unauthorized() throws Exception {
        LoginRequest request = new LoginRequest("jane.doe@example.com", "WrongPassword!");

        when(authService.login(any(LoginRequest.class)))
                .thenThrow(new BadCredentialsException("Invalid email or password"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login: 403 Forbidden when user is disabled or deleted")
    void login_DisabledUser_Returns403Forbidden() throws Exception {
        LoginRequest request = new LoginRequest("deleted@example.com", "Password@123");

        when(authService.login(any(LoginRequest.class)))
                .thenThrow(new DisabledException("Account is deleted. Access denied."));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Account Disabled"))
                .andExpect(jsonPath("$.detail").value("Account is deleted. Access denied."));
    }

    @Test
    @DisplayName("POST /api/v1/auth/refresh: 200 OK with rotated tokens when valid refresh token is in cookie")
    void refresh_ValidCookie_Returns200AndRotatedCookie() throws Exception {
        AuthResponse response = new AuthResponse(
                "new.mock.jwt.token",
                "Bearer",
                900L,
                "new-rotated-refresh-token",
                createMockUserResponse()
        );

        when(authService.refreshToken(eq("existing-refresh-token"))).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", "existing-refresh-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new.mock.jwt.token"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andExpect(cookie().value("refreshToken", "new-rotated-refresh-token"))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().path("refreshToken", "/api/v1/auth"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/refresh: 200 OK with rotated tokens when refresh token is in request body")
    void refresh_ValidRequestBody_Returns200() throws Exception {
        RefreshTokenRequest request = new RefreshTokenRequest("body-refresh-token");
        AuthResponse response = new AuthResponse(
                "new.jwt.body",
                "Bearer",
                900L,
                "new-rotated-body-token",
                createMockUserResponse()
        );

        when(authService.refreshToken(eq("body-refresh-token"))).thenReturn(response);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new.jwt.body"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().exists(HttpHeaders.SET_COOKIE))
                .andExpect(cookie().value("refreshToken", "new-rotated-body-token"))
                .andExpect(cookie().httpOnly("refreshToken", true))
                .andExpect(cookie().path("refreshToken", "/api/v1/auth"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/refresh: 401 Unauthorized when refresh token is missing")
    void refresh_MissingToken_Returns401Unauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/refresh: 401 Unauthorized when token is expired or revoked")
    void refresh_RevokedOrExpiredToken_Returns401Unauthorized() throws Exception {
        when(authService.refreshToken(eq("compromised-token")))
                .thenThrow(new InvalidTokenException("Refresh token was already revoked. Potential token theft detected. All sessions terminated."));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refreshToken", "compromised-token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token was already revoked. Potential token theft detected. All sessions terminated."));
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout: 200 OK revokes session and clears cookie")
    void logout_WithCookie_RevokesTokenAndClearsCookie() throws Exception {
        doNothing().when(authService).logout(eq("token-to-revoke"));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refreshToken", "token-to-revoke")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out successfully"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE));
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout-all: 200 OK revokes all sessions using authenticated Bearer token and clears cookie")
    void logoutAll_WithBearerToken_Returns200AndClearsCookie() throws Exception {
        doNothing().when(authService).logoutAll(eq(42L));

        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .with(jwt().jwt(builder -> builder.subject("42").claim("email", "user@shopverse.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out from all devices successfully"))
                .andExpect(header().exists(HttpHeaders.SET_COOKIE));

        verify(authService).logoutAll(42L);
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout-all: 401 Unauthorized when unauthenticated (even with cookie)")
    void logoutAll_Unauthenticated_Returns401Unauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .cookie(new Cookie("refreshToken", "unauthenticated-cookie")))
                .andExpect(status().isUnauthorized());

        verify(authService, times(0)).logoutAll(any());
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout-all: User ID strictly derived from JWT sub; client body/cookie cannot override identity")
    void logoutAll_ClientSuppliedData_DoesNotOverrideJwtSubject() throws Exception {
        doNothing().when(authService).logoutAll(eq(42L));

        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .with(jwt().jwt(builder -> builder.subject("42")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"attacker-token\"}")
                        .cookie(new Cookie("refreshToken", "other-token")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out from all devices successfully"));

        verify(authService).logoutAll(42L);
    }

    @Test
    @DisplayName("POST /api/v1/auth/logout-all: 401 Unauthorized when JWT subject is not a valid numeric user ID")
    void logoutAll_NonNumericSubject_Returns401Unauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .with(jwt().jwt(builder -> builder.subject("invalid-nan"))))
                .andExpect(status().isUnauthorized());

        verify(authService, times(0)).logoutAll(any());
    }
}

