package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.service.AdminAgentService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exposing administrative operations AI agent chat endpoints.
 * Strictly requires verified ROLE_ADMIN authority.
 */
@RestController
@RequestMapping("/api/v1/ai/admin/agent")
@PreAuthorize("hasRole('ADMIN')")
public class AdminAgentChatController {

    private static final Logger log = LoggerFactory.getLogger(AdminAgentChatController.class);

    private final AdminAgentService adminAgentService;

    public AdminAgentChatController(AdminAgentService adminAgentService) {
        this.adminAgentService = adminAgentService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String adminUserId = jwt.getSubject().trim();
        log.info("Processing Admin Operations AI request for admin user [{}] in conversation [{}]",
                adminUserId, request.conversationId());

        ChatResponse response = adminAgentService.chat(request, adminUserId);
        return ResponseEntity.ok(response);
    }
}
