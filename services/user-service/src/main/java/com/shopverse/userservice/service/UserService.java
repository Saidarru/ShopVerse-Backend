package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.AdminCreateUserRequest;
import com.shopverse.userservice.dto.AdminUserMetricsResponse;
import com.shopverse.userservice.dto.PagedResponse;
import com.shopverse.userservice.dto.UserProfileUpdateRequest;
import com.shopverse.userservice.dto.UserRegistrationRequest;
import com.shopverse.userservice.dto.UserResponse;
import com.shopverse.userservice.dto.UserSessionRevocationResponse;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.UserStatus;

public interface UserService {

    UserResponse registerUser(UserRegistrationRequest request);

    UserResponse getUserById(Long id);

    UserResponse getUserByEmail(String email);

    UserResponse updateUser(Long id, UserProfileUpdateRequest request);

    void deactivateUser(Long id);

    PagedResponse<UserResponse> searchUsersForAdmin(String q, Role role, UserStatus status, int page, int size, String sort);

    UserResponse getUserByIdForAdmin(Long id);

    UserResponse createCustomerUserForAdmin(AdminCreateUserRequest request);

    UserResponse updateUserStatusForAdmin(Long id, UserStatus targetStatus, String reason);

    UserSessionRevocationResponse revokeSessionsForAdmin(Long id, String reason);

    AdminUserMetricsResponse getUserMetricsForAdmin();
}

