package com.shopverse.aiservice.controller;

import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.dto.ConversationDetailDto;
import com.shopverse.aiservice.dto.CreateConversationRequest;
import com.shopverse.aiservice.dto.RenameConversationRequest;
import com.shopverse.aiservice.service.ChatService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller exposing customer AI shopping assistant chat and conversation history endpoints.
 * Requires authenticated customer principal.
 */
@RestController
@RequestMapping("/api/v1/ai")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Processing AI chat request for authenticated user [{}] in conversation [{}]",
                userId, request.conversationId());

        ChatResponse response = chatService.chat(request, userId);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves the current user's most recent active customer conversation with all message turns.
     * Restores conversation session on browser page reload / chatbot reopening.
     */
    @GetMapping("/conversations/active")
    public ResponseEntity<ConversationDetailDto> getActiveConversation(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Fetching latest active AI conversation for user [{}]", userId);
        return chatService.getActiveCustomerConversation(userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /**
     * Lists all customer conversations owned by the authenticated user.
     */
    @GetMapping("/conversations")
    public ResponseEntity<List<ConversationDetailDto>> getConversations(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Listing all customer AI conversations for user [{}]", userId);
        return ResponseEntity.ok(chatService.getCustomerConversations(userId));
    }

    /**
     * Retrieves a specific conversation and its message turns, verifying ownership.
     */
    @GetMapping("/conversations/{id}")
    public ResponseEntity<ConversationDetailDto> getConversationById(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Fetching customer AI conversation [{}] for user [{}]", id, userId);
        return ResponseEntity.ok(chatService.getConversationDetails(id, userId));
    }

    /**
     * Creates a new empty customer AI conversation session.
     */
    @PostMapping("/conversations")
    public ResponseEntity<ConversationDetailDto> createConversation(
            @RequestBody(required = false) CreateConversationRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        String title = request != null ? request.title() : null;
        log.info("Creating new customer AI conversation for user [{}] with requested title [{}]", userId, title);
        ConversationDetailDto created = chatService.createConversation(userId, title);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Renames an existing customer AI conversation, verifying ownership.
     */
    @PatchMapping({"/conversations/{id}", "/conversations/{id}/title"})
    public ResponseEntity<ConversationDetailDto> renameConversation(
            @PathVariable UUID id,
            @Valid @RequestBody RenameConversationRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Renaming customer AI conversation [{}] to [{}] for user [{}]", id, request.title(), userId);
        ConversationDetailDto updated = chatService.renameConversation(id, userId, request.title());
        return ResponseEntity.ok(updated);
    }

    /**
     * Archives (soft-deletes) a customer AI conversation, verifying ownership.
     */
    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Void> archiveConversation(
            @PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new IllegalStateException("Authentication context does not contain a verified JWT subject.");
        }

        String userId = jwt.getSubject().trim();
        log.info("Archiving customer AI conversation [{}] for user [{}]", id, userId);
        chatService.archiveConversation(id, userId);
        return ResponseEntity.noContent().build();
    }
}
