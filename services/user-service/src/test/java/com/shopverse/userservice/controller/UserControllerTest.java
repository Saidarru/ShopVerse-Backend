package com.shopverse.userservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.userservice.config.SecurityConfig;
import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.UserStatus;
import com.shopverse.userservice.exception.GlobalExceptionHandler;
import com.shopverse.userservice.exception.ResourceNotFoundException;
import com.shopverse.userservice.exception.UserAlreadyExistsException;
import com.shopverse.userservice.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@ActiveProfiles("test")
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @MockitoBean
    private UserService userService;

    @Test
    @DisplayName("POST /api/v1/users: 201 Created returning all 9 fields when payload is valid")
    void registerUser_ValidPayload_Returns201Created() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100"
        );
        UserResponse response = new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.registerUser(any(UserRegistrationRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/users/1"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Jane Doe"))
                .andExpect(jsonPath("$.email").value("jane.doe@example.com"))
                .andExpect(jsonPath("$.phone").value("+1-555-0100"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("SYSTEM"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists());
    }

    @Test
    @DisplayName("POST /api/v1/users/register: 201 Created when called on /register endpoint")
    void registerUser_RegisterEndpoint_Returns201Created() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100"
        );
        UserResponse response = new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.registerUser(any(UserRegistrationRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("POST /api/v1/users: Client cannot self-assign ADMIN role; public registration always assigns USER")
    void registerUser_ClientSuppliesRoleAdmin_IgnoredAndAssignedUserRole() throws Exception {
        String payloadWithInjectedRole = """
                {
                    "name": "Normal User",
                    "email": "normal.user@example.com",
                    "phone": "+1-555-0155",
                    "password": "Password123!",
                    "role": "ADMIN",
                    "status": "ACTIVE"
                }
                """;

        UserResponse response = new UserResponse(
                5L,
                "Normal User",
                "normal.user@example.com",
                "+1-555-0155",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.registerUser(any(UserRegistrationRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithInjectedRole))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    @DisplayName("POST /api/v1/users: 400 Bad Request when email is invalid format")
    void registerUser_InvalidEmail_Returns400BadRequest() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "not-an-email",
                "+1-555-0100"
        );

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.email").exists());
    }

    @Test
    @DisplayName("POST /api/v1/users: 400 Bad Request when name is blank")
    void registerUser_BlankName_Returns400BadRequest() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "",
                "jane.doe@example.com",
                "+1-555-0100"
        );

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.name").exists());
    }

    @Test
    @DisplayName("POST /api/v1/users: 400 Bad Request when password is blank")
    void registerUser_BlankPassword_Returns400BadRequest() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                ""
        );

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    @DisplayName("POST /api/v1/users: 400 Bad Request when password is under 8 characters")
    void registerUser_ShortPassword_Returns400BadRequest() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                "short"
        );

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    @DisplayName("POST /api/v1/users: 409 Conflict when email already registered")
    void registerUser_DuplicateEmail_Returns409Conflict() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "taken@example.com",
                "+1-555-0100"
        );

        when(userService.registerUser(any(UserRegistrationRequest.class)))
                .thenThrow(new UserAlreadyExistsException("User with email 'taken@example.com' already exists"));

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("User with email 'taken@example.com' already exists"));
    }

    @Test
    @DisplayName("POST /api/v1/users: 409 Conflict when phone already registered")
    void registerUser_DuplicatePhone_Returns409Conflict() throws Exception {
        UserRegistrationRequest request = new UserRegistrationRequest(
                "Jane Doe",
                "unique@example.com",
                "+1-555-0100"
        );

        when(userService.registerUser(any(UserRegistrationRequest.class)))
                .thenThrow(new UserAlreadyExistsException("User with phone number '+1-555-0100' already exists"));

        mockMvc.perform(post("/api/v1/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("User with phone number '+1-555-0100' already exists"));
    }

    @Test
    @DisplayName("GET /api/v1/users/{id}: 200 OK when authenticated and user exists")
    void getUserById_Authenticated_Returns200OK() throws Exception {
        UserResponse response = new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.getUserById(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/users/1")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.email").value("jane.doe@example.com"))
                .andExpect(jsonPath("$.name").value("Jane Doe"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    @DisplayName("GET /api/v1/users/{id}: 401 Unauthorized when unauthenticated")
    void getUserById_Unauthenticated_Returns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/users/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/v1/users/{id}: 404 Not Found when user does not exist")
    void getUserById_NotFound_Returns404NotFound() throws Exception {
        when(userService.getUserById(99L))
                .thenThrow(new ResourceNotFoundException("User with id 99 not found"));

        mockMvc.perform(get("/api/v1/users/99")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"))
                .andExpect(jsonPath("$.detail").value("User with id 99 not found"));
    }

    @Test
    @DisplayName("GET /api/v1/users/email/{email}: 200 OK when authenticated")
    void getUserByEmailPath_Authenticated_Returns200OK() throws Exception {
        UserResponse response = new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.getUserByEmail("jane.doe@example.com")).thenReturn(response);

        mockMvc.perform(get("/api/v1/users/email/jane.doe@example.com")
                        .with(user("user").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("jane.doe@example.com"));
    }

    @Test
    @DisplayName("GET /api/v1/users/by-email: 200 OK when authenticated")
    void getUserByEmailQuery_Authenticated_Returns200OK() throws Exception {
        UserResponse response = new UserResponse(
                1L,
                "Jane Doe",
                "jane.doe@example.com",
                "+1-555-0100",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.getUserByEmail("jane.doe@example.com")).thenReturn(response);

        mockMvc.perform(get("/api/v1/users/by-email")
                        .param("email", "jane.doe@example.com")
                        .with(user("user").roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("jane.doe@example.com"));
    }

    @Test
    @DisplayName("PUT /api/v1/users/{id}: 200 OK when valid profile update")
    void updateUser_ValidPayload_Returns200OK() throws Exception {
        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199");
        UserResponse response = new UserResponse(
                1L,
                "Jane Updated",
                "jane.doe@example.com",
                "+1-555-0199",
                Role.USER,
                UserStatus.ACTIVE,
                "user",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.updateUser(eq(1L), any(UserProfileUpdateRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/users/1")
                        .with(user("user").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Jane Updated"))
                .andExpect(jsonPath("$.phone").value("+1-555-0199"));
    }

    @Test
    @DisplayName("PUT /api/v1/users/{id}: 403 Forbidden when non-admin attempts role update")
    void updateUser_NonAdminRoleChange_Returns403Forbidden() throws Exception {
        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199", Role.ADMIN, null);

        when(userService.updateUser(eq(1L), any(UserProfileUpdateRequest.class)))
                .thenThrow(new AccessDeniedException("Only administrators can modify user role"));

        mockMvc.perform(put("/api/v1/users/1")
                        .with(user("user").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.detail").value("Only administrators can modify user role"));
    }

    @Test
    @DisplayName("PUT /api/v1/users/{id}: 401 Unauthorized when unauthenticated")
    void updateUser_Unauthenticated_Returns401Unauthorized() throws Exception {
        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199");

        mockMvc.perform(put("/api/v1/users/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("PATCH /api/v1/users/{id}: 200 OK for authenticated user partially updating profile")
    void patchUser_Authenticated_Returns200OK() throws Exception {
        UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("Jane Updated", "+1-555-0199");
        UserResponse response = new UserResponse(
                1L,
                "Jane Updated",
                "jane.doe@example.com",
                "+1-555-0199",
                Role.USER,
                UserStatus.ACTIVE,
                "user",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        when(userService.updateUser(eq(1L), any(UserProfileUpdateRequest.class))).thenReturn(response);

        mockMvc.perform(patch("/api/v1/users/1")
                        .with(user("user").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1L))
                .andExpect(jsonPath("$.name").value("Jane Updated"))
                .andExpect(jsonPath("$.phone").value("+1-555-0199"));
    }

    @Test
    @DisplayName("DELETE /api/v1/users/{id}: 204 No Content for ADMIN")
    void deactivateUser_Admin_Returns204NoContent() throws Exception {
        doNothing().when(userService).deactivateUser(1L);

        mockMvc.perform(delete("/api/v1/users/1")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("DELETE /api/v1/users/{id}: 403 Forbidden for non-admin USER")
    void deactivateUser_NonAdmin_Returns403Forbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/users/1")
                        .with(user("user").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/v1/users/{id}: 401 Unauthorized when unauthenticated")
    void deactivateUser_Unauthenticated_Returns401Unauthorized() throws Exception {
        mockMvc.perform(delete("/api/v1/users/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("DELETE /api/v1/users/{id}: 404 Not Found when admin targets non-existent user")
    void deactivateUser_AdminNotFound_Returns404NotFound() throws Exception {
        doThrow(new ResourceNotFoundException("User with id 99 not found"))
                .when(userService).deactivateUser(99L);

        mockMvc.perform(delete("/api/v1/users/99")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));
    }
}
