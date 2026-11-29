package com.shopverse.userservice.service;

import com.shopverse.userservice.dto.AuthResponse;
import com.shopverse.userservice.dto.LoginRequest;

public interface AuthService {

    AuthResponse login(LoginRequest request);

    AuthResponse refreshToken(String rawRefreshToken);

    void logout(String rawRefreshToken);

    void logoutAll(Long userId);
}

