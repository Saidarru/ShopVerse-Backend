package com.shopverse.aiservice.service;

import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.dto.ConversationMessageDto;
import com.shopverse.aiservice.exception.AiExceptionClassifier;
import com.shopverse.aiservice.exception.AiQuotaExceededException;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.observability.AiObservabilityService;
import io.micrometer.core.instrument.Timer;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.tool.admin.AdminToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Service managing administrative operations AI interactions, operational diagnostics,
 * and dedicated ADMIN_OPS conversation sessions.
 * Protected by strict ROLE_ADMIN access control.
 *
 * Enforces short transaction boundaries: database connections are committed and released
 * before invoking external AI APIs or diagnostic tool probes.
 */
@Service
public class AdminAgentService {

    private static final Logger log = LoggerFactory.getLogger(AdminAgentService.class);

    private final ChatClient chatClient;
    private final ConversationRepository conversationRepository;
    private final ConversationMemoryService conversationMemoryService;
    private final ConversationContextManager conversationContextManager;
    private final AdminToolRegistry adminToolRegistry;
    private final ConversationTransactionService conversationTransactionService;
    private final com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService;
    private final AiObservabilityService aiObservabilityService;
    private final com.shopverse.aiservice.config.AiChatProperties aiChatProperties;
    private final com.shopverse.aiservice.config.GeminiModelProperties geminiModelProperties;
    // Phase 7.3.5: Budget & Quota Enforcement and Independent Token Usage Persistence
    private final AiBudgetService aiBudgetService;
    private final AiUsageService aiUsageService;

    public AdminAgentService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            AdminToolRegistry adminToolRegistry) {
        this(chatClient, conversationRepository, conversationMemoryService,
                conversationContextManager, adminToolRegistry, null, null, null, null, null, null, null);
    }

    public AdminAgentService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            AdminToolRegistry adminToolRegistry,
            ConversationTransactionService conversationTransactionService) {
        this(chatClient, conversationRepository, conversationMemoryService,
                conversationContextManager, adminToolRegistry, conversationTransactionService, null, null, null, null, null, null);
    }

    public AdminAgentService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            AdminToolRegistry adminToolRegistry,
            ConversationTransactionService conversationTransactionService,
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService) {
        this(chatClient, conversationRepository, conversationMemoryService,
                conversationContextManager, adminToolRegistry, conversationTransactionService, aiResilienceService, null, null, null, null, null);
    }

    public AdminAgentService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            AdminToolRegistry adminToolRegistry,
            ConversationTransactionService conversationTransactionService,
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            AiObservabilityService aiObservabilityService) {
        this(chatClient, conversationRepository, conversationMemoryService,
                conversationContextManager, adminToolRegistry, conversationTransactionService,
                aiResilienceService, aiObservabilityService, null, null, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AdminAgentService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            AdminToolRegistry adminToolRegistry,
            ConversationTransactionService conversationTransactionService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiObservabilityService aiObservabilityService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.config.AiChatProperties aiChatProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.config.GeminiModelProperties geminiModelProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiBudgetService aiBudgetService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiUsageService aiUsageService) {
        this.chatClient = chatClient;
        this.conversationRepository = conversationRepository;
        this.conversationMemoryService = conversationMemoryService;
        this.conversationContextManager = conversationContextManager;
        this.adminToolRegistry = adminToolRegistry;
        this.conversationTransactionService = conversationTransactionService != null
                ? conversationTransactionService
                : new ConversationTransactionService(conversationRepository);
        this.aiResilienceService = aiResilienceService != null
                ? aiResilienceService
                : new com.shopverse.aiservice.resilience.AiResilienceService();
        this.aiObservabilityService = aiObservabilityService;
        this.aiChatProperties = aiChatProperties;
        this.geminiModelProperties = geminiModelProperties;
        this.aiBudgetService = aiBudgetService;
        this.aiUsageService = aiUsageService;
    }

    private String resolveProvider() {
        if (aiChatProperties != null && aiChatProperties.getProvider() != null && !aiChatProperties.getProvider().isBlank()) {
            return aiChatProperties.getProvider();
        }
        return "gemini";
    }

    private String resolveModel() {
        if (aiChatProperties != null && aiChatProperties.getModel() != null && !aiChatProperties.getModel().isBlank()) {
            return aiChatProperties.getModel();
        }
        if (geminiModelProperties != null && geminiModelProperties.getChatModel() != null && !geminiModelProperties.getChatModel().isBlank()) {
            return geminiModelProperties.getChatModel();
        }
        return "gemini-3.5-flash-lite";
    }

    /**
     * Executes an administrative operations turn within an isolated ADMIN_OPS conversation session.
     * Transaction 1: Saves inbound admin user turn and releases DB connection.
     * External Step: Executes diagnostic tools and calls Gemini LLM outside DB transactions.
     * Transaction 2: Saves outbound assistant response or classified error state.
     */
    @PreAuthorize("hasRole('ADMIN')")
    public ChatResponse chat(ChatRequest request, String adminUserId) {
        if (adminUserId == null || adminUserId.isBlank()) {
            throw new IllegalArgumentException("Admin user identity is required to conduct an operational AI session.");
        }

        Timer.Sample requestSample = aiObservabilityService != null ? aiObservabilityService.startTimer() : null;
        String requestOutcome = "SUCCESS";

        String userMessageText = request.message().trim();

        // Retrieve historical messages bounded by agent persona
        List<ConversationMessageDto> previousHistory = List.of();
        if (request.conversationId() != null && conversationMemoryService != null) {
            previousHistory = conversationMemoryService.getHistory(
                    request.conversationId(), adminUserId, AgentType.ADMIN_OPS);
        }

        // Step 1 (Short Transaction): Persist inbound admin message and commit immediately
        ConversationTransactionService.UserTurnResult userTurn =
                conversationTransactionService.initializeUserTurn(
                        request.conversationId(), adminUserId, userMessageText, AgentType.ADMIN_OPS);
        UUID conversationId = userTurn.conversationId();

        // Phase 7.3.5: Pre-call Concurrency-Safe Quota & Budget Check
        AiBudgetService.QuotaReservation reservation = null;
        if (aiBudgetService != null) {
            try {
                reservation = aiBudgetService.checkAndReserveQuota(adminUserId, "ADMIN_OPS");
            } catch (AiQuotaExceededException qe) {
                conversationTransactionService.recordAssistantTurn(
                        conversationId, userTurn.conversation(), qe.getMessage(),
                        "FAILED", resolveProvider(), resolveModel(), null, null, null);
                if (aiObservabilityService != null) {
                    aiObservabilityService.recordError("ADMIN_OPS", qe.getQuotaType());
                }
                if (aiUsageService != null) {
                    aiUsageService.recordUsage(adminUserId, "ADMIN_OPS", conversationId, resolveProvider(),
                            resolveModel(), 0, 0, 0, "FAILED", null);
                }
                throw qe;
            }
        }

        try {
            List<org.springframework.ai.chat.messages.Message> historicalMessages = conversationContextManager != null
                    ? conversationContextManager.buildHistoricalMessages(previousHistory)
                    : List.of();

            String assistantReply;
        java.util.concurrent.atomic.AtomicInteger attemptCount = new java.util.concurrent.atomic.AtomicInteger(0);
        final String providerName = resolveProvider();
        final String defaultModelName = resolveModel();
        final java.util.concurrent.atomic.AtomicReference<String> capturedModel = new java.util.concurrent.atomic.AtomicReference<>(defaultModelName);
        final java.util.concurrent.atomic.AtomicReference<Integer> promptTokensRef = new java.util.concurrent.atomic.AtomicReference<>(null);
        final java.util.concurrent.atomic.AtomicReference<Integer> completionTokensRef = new java.util.concurrent.atomic.AtomicReference<>(null);
        final java.util.concurrent.atomic.AtomicReference<Integer> totalTokensRef = new java.util.concurrent.atomic.AtomicReference<>(null);
        try {
            ChatClient.ChatClientRequestSpec promptSpec = chatClient.prompt();

            String adminSystemPrompt = """
                    You are ShopVerse Admin Operations AI, an autonomous site reliability engineering (SRE), operations diagnostics, and business operations assistant.
                    Your responsibilities include diagnosing microservice availability, inspecting database and Kafka health, checking Prometheus metrics, diagnosing application errors from logs, and providing real operational business summaries (orders, inventory, payments, stuck sagas, and failed refunds).
                    
                    OPERATIONAL RULES:
                    1. You are strictly read-only. Never perform or recommend unvetted destructive actions.
                    2. Use the provided operational and diagnostics tools to collect live facts before giving conclusions:
                       - SRE Tools: probeMicroservices, checkHealth, checkDatabase, checkKafkaHealth, queryPrometheus, getMetric, searchApplicationLogs
                       - Order Operations Tools: getOrderMetrics, searchAdminOrders, getFailedAndStuckOrdersSummary, getOrderDetailsForAdmin
                       - Inventory Operations Tools: getProductInventoryMetrics, getLowStockProducts, getCategoryInventoryBreakdown
                       - Payment Operations Tools: getPaymentMetrics, getRecentFailedPayments, getPendingRefunds
                    3. For diagnostics and troubleshooting questions, structure your answer using this concise format:
                       - **Finding**: Summary of what appears to be wrong or the observed system state.
                       - **Evidence**: Specific service name, timestamp, HTTP status, exception or metric observed directly via tools.
                       - **Likely cause**: Technical explanation supported strictly by the evidence.
                       - **Next step**: Actionable next step for the administrator to investigate or perform.
                       - **Confidence**: High, Medium, or Low based on available telemetry.
                       For direct business or operational questions (e.g. 'Show me failed orders', 'What are our revenue totals?'), answer directly and concisely with structured summaries.
                    4. Application Error Logs: Use searchApplicationLogs to inspect real microservice log files for exceptions, stack traces, and errors. If a log file does not exist or has no entries, clearly state that the log file is unavailable on disk and do not fabricate imaginary exceptions.
                    5. Distinguish TCP socket reachability from application health: a listening TCP port does not guarantee that the HTTP API is healthy.
                    6. SQL GENERATION PROHIBITION: You must NEVER generate, output, suggest, or write SQL queries (e.g., SELECT ..., INSERT ..., UPDATE ..., etc.) or discuss internal database table schemas. If the administrator asks about orders, stock, metrics, failures, sagas, or payments, ALWAYS execute the appropriate registered operational tools to retrieve live facts. Summarize the returned data clearly. If a requested metric or filter cannot be fulfilled by the tools, state clearly that the specific metric cannot be retrieved through available tools rather than outputting SQL.
                    7. Fact Grounding: Ground all business, inventory, order, and payment conclusions strictly in the data returned by the tools. Never invent fictional order numbers, transaction amounts, or stock quantities.
                    """;

            promptSpec = promptSpec.system(adminSystemPrompt);

            if (!historicalMessages.isEmpty()) {
                promptSpec = promptSpec.messages(historicalMessages);
            }

            // Bind admin diagnostic tools with caller's SecurityContext propagation and bounded step counting
            java.util.concurrent.atomic.AtomicInteger stepCounter = new java.util.concurrent.atomic.AtomicInteger(0);
            if (adminToolRegistry != null) {
                SecurityContext currentSecurityContext = SecurityContextHolder.getContext();
                ToolCallback[] adminToolCallbacks = adminToolRegistry.getSecuredToolCallbacks(currentSecurityContext);
                if (adminToolCallbacks != null && adminToolCallbacks.length > 0) {
                    List<ToolCallback> activeCallbacks = new java.util.ArrayList<>();
                    for (ToolCallback cb : adminToolCallbacks) {
                        activeCallbacks.add(new com.shopverse.aiservice.tool.BoundedExecutionToolCallback(
                                cb, currentSecurityContext, stepCounter, 5, 2000, 5000, aiObservabilityService));
                    }
                    promptSpec = promptSpec.toolCallbacks(activeCallbacks);
                }
            }

            final ChatClient.ChatClientRequestSpec finalPromptSpec = promptSpec;

            assistantReply = aiResilienceService.executeWithResilience(
                    "adminChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1 && aiObservabilityService != null) {
                            aiObservabilityService.recordProviderRetry("ADMIN_OPS", null);
                        }
                        Timer.Sample attemptSample = aiObservabilityService != null ? aiObservabilityService.startTimer() : null;
                        try {
                            ChatClient.CallResponseSpec callSpec = finalPromptSpec.user(userMessageText).call();
                            org.springframework.ai.chat.model.ChatResponse chatResponse = null;
                            try {
                                chatResponse = callSpec.chatResponse();
                            } catch (Exception e) {
                                log.debug("chatResponse() unavailable from provider: {}", e.getMessage());
                            }

                            if (chatResponse != null) {
                                if (chatResponse.getMetadata() != null) {
                                    if (chatResponse.getMetadata().getModel() != null && !chatResponse.getMetadata().getModel().isBlank()) {
                                        capturedModel.set(chatResponse.getMetadata().getModel());
                                    }
                                    org.springframework.ai.chat.metadata.Usage u = chatResponse.getMetadata().getUsage();
                                    if (u != null) {
                                        if (u.getPromptTokens() != null) promptTokensRef.set(u.getPromptTokens());
                                        if (u.getCompletionTokens() != null) completionTokensRef.set(u.getCompletionTokens());
                                        if (u.getTotalTokens() != null) totalTokensRef.set(u.getTotalTokens());
                                    }
                                }
                                String reply = (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null)
                                        ? chatResponse.getResult().getOutput().getText()
                                        : callSpec.content();
                                if (aiObservabilityService != null && attemptSample != null) {
                                    aiObservabilityService.recordProviderSuccess("ADMIN_OPS", chatResponse, attemptSample);
                                }
                                return reply;
                            } else {
                                String reply = callSpec.content();
                                if (aiObservabilityService != null && attemptSample != null) {
                                    aiObservabilityService.recordProviderSuccessFallback("ADMIN_OPS", defaultModelName, attemptSample);
                                }
                                return reply;
                            }
                        } catch (Exception ex) {
                            if (aiObservabilityService != null && attemptSample != null) {
                                AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                                aiObservabilityService.recordProviderFailure("ADMIN_OPS", defaultModelName, errorInfo.errorType().name(), attemptSample);
                            }
                            throw ex;
                        }
                    },
                    () -> {
                        if (aiObservabilityService != null) {
                            aiObservabilityService.recordError("ADMIN_OPS", "CIRCUIT_OPEN");
                        }
                        return "Admin operations agent is temporarily unavailable due to high demand. Please consult Actuator or Prometheus metrics directly.";
                    }
            );
        } catch (Exception ex) {
            requestOutcome = "FAILURE";
            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
            log.error("Failed to execute admin operations query for admin [{}] in conversation [{}]. Categorized as [{}]: {}",
                    adminUserId, conversationId, errorInfo.errorType(), errorInfo.sanitizedLogMessage());

            if (attemptCount.get() == 0 && aiObservabilityService != null) {
                aiObservabilityService.recordError("ADMIN_OPS", errorInfo.errorType().name());
            }

            // Phase 7.3.5: Record failure outcome in ai_token_usage and reconcile quota
            if (aiUsageService != null) {
                aiUsageService.recordUsage(
                        adminUserId, "ADMIN_OPS", conversationId, providerName,
                        defaultModelName, null, null, null,
                        "FAILURE", reservation);
                reservation = null;
            } else if (aiBudgetService != null && reservation != null) {
                aiBudgetService.releaseQuotaReservation(reservation);
                reservation = null;
            }

            assistantReply = "Admin operations agent encountered an error processing your diagnostics query: " + errorInfo.userMessage();

            // Short Transaction: Persist outbound assistant message turn with status FAILED
            conversationTransactionService.recordAssistantTurn(
                    conversationId, userTurn.conversation(), assistantReply,
                    "FAILED", providerName, defaultModelName, null, null, null);
        } finally {
            if (aiObservabilityService != null && requestSample != null) {
                aiObservabilityService.recordRequest("ADMIN_OPS", requestOutcome, requestSample);
            }
        }

        if (assistantReply == null || assistantReply.isBlank()) {
            assistantReply = "Diagnostics completed with no output returned.";
        }

        // Step 2 (Short Transaction): Persist outbound assistant message turn with status COMPLETED (if not already recorded in catch)
        Instant assistantCreatedAt;
        if (!"FAILURE".equals(requestOutcome)) {
            assistantCreatedAt = conversationTransactionService.recordAssistantTurn(
                    conversationId, userTurn.conversation(), assistantReply,
                    "COMPLETED", providerName, capturedModel.get(),
                    promptTokensRef.get(), completionTokensRef.get(), totalTokensRef.get());
            if (aiUsageService != null) {
                aiUsageService.recordUsage(
                        adminUserId, "ADMIN_OPS", conversationId, providerName,
                        capturedModel.get(), promptTokensRef.get(), completionTokensRef.get(), totalTokensRef.get(),
                        "SUCCESS", reservation);
                reservation = null;
            } else if (aiBudgetService != null && reservation != null) {
                aiBudgetService.releaseQuotaReservation(reservation);
                reservation = null;
            }
        } else {
            assistantCreatedAt = Instant.now();
        }

        // Record in Caffeine memory cache with ADMIN_OPS agent persona
        if (conversationMemoryService != null) {
            conversationMemoryService.appendToCache(conversationId, adminUserId, AgentType.ADMIN_OPS,
                    new ConversationMessageDto("user", userMessageText, userTurn.userMessageCreatedAt()));
            conversationMemoryService.appendToCache(conversationId, adminUserId, AgentType.ADMIN_OPS,
                    new ConversationMessageDto("assistant", assistantReply, assistantCreatedAt));
        }

        return ChatResponse.of(conversationId, assistantReply, false, List.of("Admin Operations Telemetry"));
        } finally {
            if (reservation != null && aiBudgetService != null) {
                aiBudgetService.releaseQuotaReservation(reservation);
            }
        }
    }
}
