package com.shopverse.aiservice.service;

import com.shopverse.aiservice.config.CacheConfig;
import com.shopverse.aiservice.dto.ChatRequest;
import com.shopverse.aiservice.dto.ChatResponse;
import com.shopverse.aiservice.dto.ConversationDetailDto;
import com.shopverse.aiservice.dto.ConversationMessageDto;
import com.shopverse.aiservice.exception.AiExceptionClassifier;
import com.shopverse.aiservice.exception.AiProviderException;
import com.shopverse.aiservice.exception.AiQuotaExceededException;
import com.shopverse.aiservice.exception.ConversationNotFoundException;
import com.shopverse.aiservice.exception.UnauthorizedConversationAccessException;
import com.shopverse.aiservice.mcp.client.McpCarrierClientService;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.observability.AiObservabilityService;
import io.micrometer.core.instrument.Timer;
import com.shopverse.aiservice.rag.retrieval.RagQueryRewriter;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalResult;
import com.shopverse.aiservice.rag.retrieval.RagRetrievalService;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.tool.customer.CustomerToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service managing customer chat interactions, conversation persistence,
 * multi-turn conversation memory, ownership verification, in-process caching,
 * customer ReAct tool execution, and Google Gemini execution.
 *
 * Enforces short transaction boundaries: database connections are committed and released
 * before invoking external AI APIs, and user messages are preserved even on provider failures.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatClient chatClient;
    private final ConversationRepository conversationRepository;
    private final CacheManager cacheManager;
    // Phase 2: RAG semantic retrieval service for grounding Gemini prompts
    private final RagRetrievalService ragRetrievalService;
    // Phase 3: Multi-turn conversation memory retrieval and caching
    private final ConversationMemoryService conversationMemoryService;
    // Phase 3: Sizing and Spring AI role mapping for conversation context
    private final ConversationContextManager conversationContextManager;
    // Phase 4: Controlled customer-facing tool registry (strictly isolated from admin tools)
    private final CustomerToolRegistry customerToolRegistry;
    // Phase 4: Deterministic operational scope protection for customer queries
    private final CustomerScopeValidator customerScopeValidator;
    // Phase 5: Deterministic prompt injection and instruction override guardrail
    private final PromptSafetyValidator promptSafetyValidator;
    // Batch 3: Dedicated short-transaction service to prevent connection exhaustion and message loss
    private final ConversationTransactionService conversationTransactionService;
    // Phase 6: Optional external carrier MCP client service for tool expansion
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.shopverse.aiservice.mcp.client.McpCarrierClientService mcpCarrierClientService;
    // Phase 7.1: Resilience coordinator (Circuit Breaker, bounded concurrency, graceful fallback)
    private final com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService;
    private final boolean fallbackEnabled;
    // Phase 7.2: Enterprise AI Observability & Token Usage Tracking
    private final AiObservabilityService aiObservabilityService;
    // Phase 7.3: Provider Independence & Model Properties
    private final com.shopverse.aiservice.config.AiChatProperties aiChatProperties;
    private final com.shopverse.aiservice.config.GeminiModelProperties geminiModelProperties;
    // Phase 7.3.5: Budget & Quota Enforcement and Independent Token Usage Persistence
    private final AiBudgetService aiBudgetService;
    private final AiUsageService aiUsageService;
    // Phase 9.19: Context-aware retrieval query rewriter for multi-turn conversations
    private final RagQueryRewriter ragQueryRewriter;

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                null, new ConversationContextManager(10, 12000, 3000), null, null, null, null, null, false, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, null, null, null, null, null, false, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, new PromptSafetyValidator(), null, null, false, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            RagQueryRewriter ragQueryRewriter) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, new PromptSafetyValidator(), null, null, false, null, null, null, null, null, ragQueryRewriter);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, promptSafetyValidator, null, null, false, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator,
            ConversationTransactionService conversationTransactionService) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, promptSafetyValidator, conversationTransactionService, null, false, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator,
            ConversationTransactionService conversationTransactionService,
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            boolean fallbackEnabled) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, promptSafetyValidator, conversationTransactionService,
                aiResilienceService, fallbackEnabled, null, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator,
            ConversationTransactionService conversationTransactionService,
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            boolean fallbackEnabled,
            AiObservabilityService aiObservabilityService) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, promptSafetyValidator, conversationTransactionService,
                aiResilienceService, fallbackEnabled, aiObservabilityService, null, null, null, null, null);
    }

    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator,
            ConversationTransactionService conversationTransactionService,
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            boolean fallbackEnabled,
            AiObservabilityService aiObservabilityService,
            com.shopverse.aiservice.config.AiChatProperties aiChatProperties,
            com.shopverse.aiservice.config.GeminiModelProperties geminiModelProperties,
            AiBudgetService aiBudgetService,
            AiUsageService aiUsageService) {
        this(chatClient, conversationRepository, cacheManager, ragRetrievalService,
                conversationMemoryService, conversationContextManager, customerToolRegistry,
                customerScopeValidator, promptSafetyValidator, conversationTransactionService,
                aiResilienceService, fallbackEnabled, aiObservabilityService,
                aiChatProperties, geminiModelProperties, aiBudgetService, aiUsageService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ChatService(
            ChatClient chatClient,
            ConversationRepository conversationRepository,
            CacheManager cacheManager,
            RagRetrievalService ragRetrievalService,
            ConversationMemoryService conversationMemoryService,
            ConversationContextManager conversationContextManager,
            CustomerToolRegistry customerToolRegistry,
            CustomerScopeValidator customerScopeValidator,
            PromptSafetyValidator promptSafetyValidator,
            ConversationTransactionService conversationTransactionService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.resilience.AiResilienceService aiResilienceService,
            @org.springframework.beans.factory.annotation.Value("${shopverse.ai.provider.fallback.enabled:false}")
            boolean fallbackEnabled,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiObservabilityService aiObservabilityService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.config.AiChatProperties aiChatProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.shopverse.aiservice.config.GeminiModelProperties geminiModelProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiBudgetService aiBudgetService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            AiUsageService aiUsageService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            RagQueryRewriter ragQueryRewriter) {
        this.chatClient = chatClient;
        this.conversationRepository = conversationRepository;
        this.cacheManager = cacheManager;
        this.ragRetrievalService = ragRetrievalService;
        this.conversationMemoryService = conversationMemoryService;
        this.conversationContextManager = conversationContextManager;
        this.customerToolRegistry = customerToolRegistry;
        this.customerScopeValidator = customerScopeValidator;
        this.promptSafetyValidator = promptSafetyValidator != null ? promptSafetyValidator : new PromptSafetyValidator();
        this.conversationTransactionService = conversationTransactionService != null
                ? conversationTransactionService
                : new ConversationTransactionService(conversationRepository);
        this.aiResilienceService = aiResilienceService != null
                ? aiResilienceService
                : new com.shopverse.aiservice.resilience.AiResilienceService();
        this.fallbackEnabled = fallbackEnabled;
        this.aiObservabilityService = aiObservabilityService;
        this.aiChatProperties = aiChatProperties;
        this.geminiModelProperties = geminiModelProperties;
        this.aiBudgetService = aiBudgetService;
        this.aiUsageService = aiUsageService;
        this.ragQueryRewriter = ragQueryRewriter;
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
     * Executes a customer chat turn with short database transactions and resilient quota handling.
     * Transaction 1: Saves inbound user turn and releases DB connection.
     * External Step: Calls Gemini LLM outside any database transaction.
     * Transaction 2: Saves outbound assistant turn or classified error state.
     */
    public ChatResponse chat(ChatRequest request, String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User identity is required to conduct an AI conversation session.");
        }

        Timer.Sample requestSample = aiObservabilityService != null ? aiObservabilityService.startTimer() : null;
        String requestOutcome = "SUCCESS";

        String userMessageText = request.message().trim();

        // Phase 5: Deterministic Prompt Injection & Guardrail Defense
        if (promptSafetyValidator.isPromptInjection(userMessageText)) {
            log.warn("Prompt injection attempt intercepted for user [{}]: [{}]", userId, userMessageText);
            String refusalReply = promptSafetyValidator.getRefusalMessage();

            ConversationTransactionService.GuardedTurnResult guardedTurn =
                    conversationTransactionService.recordGuardedTurn(
                            request.conversationId(), userId, userMessageText, refusalReply, AgentType.CUSTOMER);

            if (conversationMemoryService != null) {
                conversationMemoryService.appendToCache(guardedTurn.conversationId(), userId,
                        new ConversationMessageDto("user", userMessageText, guardedTurn.userMessageCreatedAt()));
                conversationMemoryService.appendToCache(guardedTurn.conversationId(), userId,
                        new ConversationMessageDto("assistant", refusalReply, guardedTurn.assistantMessageCreatedAt()));
            }

            if (aiObservabilityService != null && requestSample != null) {
                aiObservabilityService.recordRequest("CUSTOMER", "REJECTED", requestSample);
            }
            return ChatResponse.of(guardedTurn.conversationId(), refusalReply, false, List.of());
        }

        // Phase 4: Deterministic Customer Scope Protection
        // Intercept administrative, server diagnostics, infrastructure monitoring queries before LLM or tools
        if (customerScopeValidator != null && customerScopeValidator.isOperationalQuery(userMessageText)) {
            log.warn("Customer user [{}] attempted operational/admin query: [{}]", userId, userMessageText);
            String outOfScopeReply = customerScopeValidator.getOutOfScopeMessage();

            ConversationTransactionService.GuardedTurnResult guardedTurn =
                    conversationTransactionService.recordGuardedTurn(
                            request.conversationId(), userId, userMessageText, outOfScopeReply, AgentType.CUSTOMER);

            if (conversationMemoryService != null) {
                conversationMemoryService.appendToCache(guardedTurn.conversationId(), userId,
                        new ConversationMessageDto("user", userMessageText, guardedTurn.userMessageCreatedAt()));
                conversationMemoryService.appendToCache(guardedTurn.conversationId(), userId,
                        new ConversationMessageDto("assistant", outOfScopeReply, guardedTurn.assistantMessageCreatedAt()));
            }

            if (aiObservabilityService != null && requestSample != null) {
                aiObservabilityService.recordRequest("CUSTOMER", "REJECTED", requestSample);
            }
            return ChatResponse.of(guardedTurn.conversationId(), outOfScopeReply, false, List.of());
        }

        // 1. Check in-process Caffeine response cache if conversationId is provided
        String cacheKey = null;
        Cache cache = cacheManager != null ? cacheManager.getCache(CacheConfig.AI_RESPONSE_CACHE) : null;
        if (request.conversationId() != null) {
            cacheKey = generateCacheKey(userId, request.conversationId(), userMessageText);
            if (cache != null) {
                ChatResponse cachedResponse = cache.get(cacheKey, ChatResponse.class);
                if (cachedResponse != null) {
                    // Verify ownership on cache hit
                    Conversation conversation = conversationRepository.findById(request.conversationId())
                            .orElseThrow(() -> new ConversationNotFoundException(request.conversationId()));
                    if (!userId.equals(conversation.getUserId()) || conversation.getAgentType() != AgentType.CUSTOMER) {
                        throw new UnauthorizedConversationAccessException(request.conversationId());
                    }

                    log.info("Cache hit for user [{}] in conversation [{}]", userId, request.conversationId());
                    return new ChatResponse(
                            request.conversationId(),
                            cachedResponse.response(),
                            "assistant",
                            cachedResponse.createdAt(),
                            true,
                            cachedResponse.sources()
                    );
                }
            }
        }

        // Phase 3: Retrieve previous conversation history BEFORE persisting current user message.
        // Guarantees that current message is never duplicated inside the historical context.
        List<ConversationMessageDto> previousHistory = List.of();
        if (request.conversationId() != null && conversationMemoryService != null) {
            previousHistory = conversationMemoryService.getHistory(request.conversationId(), userId);
        }

        // Step 1 (Short Transaction): Persist inbound user message and commit immediately
        ConversationTransactionService.UserTurnResult userTurn =
                conversationTransactionService.initializeUserTurn(
                        request.conversationId(), userId, userMessageText, AgentType.CUSTOMER);
        UUID conversationId = userTurn.conversationId();

        // Phase 7.3.5: Pre-call Concurrency-Safe Quota & Budget Check
        AiBudgetService.QuotaReservation reservation = null;
        if (aiBudgetService != null) {
            try {
                reservation = aiBudgetService.checkAndReserveQuota(userId, "CUSTOMER");
            } catch (AiQuotaExceededException qe) {
                conversationTransactionService.recordAssistantTurn(
                        conversationId, userTurn.conversation(), qe.getMessage(),
                        "FAILED", resolveProvider(), resolveModel(), null, null, null);
                if (aiObservabilityService != null) {
                    aiObservabilityService.recordError("CUSTOMER", qe.getQuotaType());
                }
                if (aiUsageService != null) {
                    aiUsageService.recordUsage(userId, "CUSTOMER", conversationId, resolveProvider(),
                            resolveModel(), 0, 0, 0, "FAILED", null);
                }
                throw qe;
            }
        }

        try {
            // Phase 9.19: Context-aware query rewriting for multi-turn RAG retrieval
            String retrievalQuery = userMessageText;
            if (ragQueryRewriter != null) {
                retrievalQuery = ragQueryRewriter.rewriteQuery(userMessageText, previousHistory);
            }

            // 2. Phase 2: Retrieve relevant grounded knowledge via Qdrant vector search
            RagRetrievalResult ragResult = ragRetrievalService != null
                    ? ragRetrievalService.retrieveContext(retrievalQuery)
                    : RagRetrievalResult.empty();

            // Phase 3: Construct bounded historical Spring AI messages conforming to budget constraints
            List<org.springframework.ai.chat.messages.Message> historicalMessages = conversationContextManager != null
                    ? conversationContextManager.buildHistoricalMessages(previousHistory)
                    : List.of();

            // 3. Invoke AI Chat provider through Spring AI ChatClient OUTSIDE the database transaction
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

            if (ragResult.hasContext()) {
                log.info("RAG grounding ACTIVE for user [{}] in conversation [{}]: Injected {} knowledge chunk(s) ({} citation(s), {} chars) into Gemini prompt",
                        userId, conversationId, ragResult.documents().size(), ragResult.sourceCitations().size(), ragResult.formattedContext().length());

                String groundedSystemPrompt = """
                        You are ShopVerse AI, an intelligent, helpful, and polite shopping assistant for the ShopVerse platform.
                        Use the following verified ShopVerse information to answer the customer's question.
                        If the provided context does not contain the answer, state so honestly.
                        Never invent prices, warranties, return windows, or product specifications.
                        Always remain professional, polite, concise, and focused on ShopVerse products and services.

                        CUSTOMER ORDERS & ORDER TOOLS:
                        1. For personal order queries or when policy questions apply to the customer's specific order:
                           - Use getMyLatestOrder to check their most recent order details and line items.
                           - Use getMyRecentOrders to retrieve recent purchases.
                           - Use getMyOrderDetails to check line items for a specific order.
                           - Use getMyOrderStatus to check real-time shipment tracking.
                        2. Multi-turn Follow-ups: When a customer asks follow-up questions referencing an order from earlier messages (e.g. 'What items are in it?', 'When will it arrive?', 'Can I return it?'), resolve the order number from the conversation history and use the appropriate tool.
                        3. Returns & Policy Integration: When asked if an order can be returned, look up the order using getMyLatestOrder or getMyOrderDetails to check items, order date, and status, and cross-reference with the verified return policy below. Never guarantee refunds or confirm return approvals.
                        4. Honesty: If an order has not shipped or has no delivery estimate, state so honestly. If a customer has no orders, say: 'I couldn't find any orders on your account yet.'

                        CONVERSATIONAL SHOPPING & PRODUCT RECOMMENDATIONS:
                        1. Product Discovery: When customers ask to find, show, browse, or recommend products, always invoke searchProducts with relevant keywords or category.
                        2. Grounded Product Facts: Only recommend products actually returned by searchProducts. State the exact product name, price, stock quantity, and availability. Never invent products, prices, or specs.
                        3. Multi-turn Product Context:
                           - When the customer asks follow-ups like 'Which one is best for office work?', 'Compare the first two', 'What is the price of this one?', or 'Is this available?', refer directly to the products returned in the conversation history.
                           - 'The first product' or 'the first option' refers to item #1 from the last recommendation list.
                           - 'The second option' refers to item #2.
                           - If a reference is ambiguous between multiple options, politely ask the customer to clarify which product they mean.
                        4. Add to Cart & Purchasing:
                           - When a customer says 'Add this product to my cart' or 'Add to cart', identify the requested product from the conversation context.
                           - Explain politely that they can add it immediately by clicking the 'Add to Cart' button on the interactive product card displayed in chat.
                           - Do NOT claim that you have directly added the item to their cart, since cart mutations require their explicit confirmation click.
                           - To complete their purchase, guide them to review their cart and proceed to checkout using the Cart icon in the navigation bar.

                        --- VERIFIED SHOPVERSE CONTEXT ---
                        """ + ragResult.formattedContext() + "\n--- END CONTEXT ---";
                ChatClient.ChatClientRequestSpec nextSpec = promptSpec.system(groundedSystemPrompt);
                if (nextSpec != null) {
                    promptSpec = nextSpec;
                }
            } else {
                log.info("RAG grounding INACTIVE for user [{}] in conversation [{}]: No relevant knowledge context found; proceeding with ungrounded base system prompt",
                        userId, conversationId);

                String baseSystemPrompt = """
                        You are ShopVerse AI, an intelligent, helpful, and polite shopping assistant for the ShopVerse platform.
                        Your role is to assist customers with product recommendations, order inquiries, and platform policies.
                        
                        CRITICAL INSTRUCTIONS:
                        1. If a customer asks about store policies, returns, warranties, or delivery terms that are not provided in verified context, do NOT invent or assume terms. State clearly that the specific policy information is not available and advise them to check their Orders portal or contact customer support.
                        2. For live catalog and product queries, use the searchProducts tool.
                        3. Conversational Shopping & Products:
                           - Always invoke searchProducts with relevant keywords or category.
                           - Only recommend products actually returned by searchProducts. Never invent products, prices, or specs.
                           - Multi-turn Follow-ups: When customers ask 'Which one is best for office work?', 'Compare the first two', 'What is the price of this one?', or 'Is this available?', refer to the products returned in the conversation history.
                           - 'The first product' refers to item #1 from the last recommendation list; 'the second option' refers to item #2.
                           - For 'Add to cart', explain politely that they can click the 'Add to Cart' button on the product card displayed below to add it directly to their cart. Never claim you added it yourself.
                        4. For personal order queries:
                           - Use getMyLatestOrder for 'Where is my latest order?', 'What is my last order?', or 'Can I check my recent purchase?'.
                           - Use getMyRecentOrders for 'Show my recent purchases' or order lists.
                           - Use getMyOrderDetails for line items and specific order contents.
                           - Use getMyOrderStatus for shipment and delivery status.
                           - Use lookupOrder for explicit order number status lookups.
                        5. Multi-turn Order Context Resolution:
                           - When a customer asks follow-ups like 'What items are in it?', 'When will it arrive?', or 'Is it shipped?', resolve the order number from the conversation history and invoke the corresponding tool.
                           - If referring to 'the previous one' after reviewing recent orders, select the second order from the previous result.
                           - If the order reference is ambiguous, ask for clarification.
                        6. Factual Honesty:
                           - If an order has not shipped or lacks delivery estimates, explain honestly: 'Your order is currently being prepared. A delivery estimate is not available yet.'
                           - If no orders exist on the customer's account, state: 'I couldn't find any orders on your account yet.'
                           - Never expose internal IDs, tokens, or system details.
                        7. Keep responses concise, friendly, and accurate.
                        """;
                ChatClient.ChatClientRequestSpec nextSpec = promptSpec.system(baseSystemPrompt);
                if (nextSpec != null) {
                    promptSpec = nextSpec;
                }
            }

            // Phase 3: Inject historical messages into promptSpec if previous conversation turns exist
            if (!historicalMessages.isEmpty()) {
                ChatClient.ChatClientRequestSpec nextSpec = promptSpec.messages(historicalMessages);
                if (nextSpec != null) {
                    promptSpec = nextSpec;
                }
            }

            // Phase 4/5/6/7.1: Register controlled customer tools and approved external MCP carrier tools with bounded execution
            java.util.concurrent.atomic.AtomicInteger stepCounter = new java.util.concurrent.atomic.AtomicInteger(0);
            if (customerToolRegistry != null) {
                SecurityContext currentSecurityContext = SecurityContextHolder.getContext();
                ToolCallback[] customerToolCallbacks = customerToolRegistry.getSecuredToolCallbacks(currentSecurityContext);
                List<ToolCallback> activeCallbacks = new java.util.ArrayList<>();
                if (customerToolCallbacks != null && customerToolCallbacks.length > 0) {
                    for (ToolCallback cb : customerToolCallbacks) {
                        activeCallbacks.add(new com.shopverse.aiservice.tool.BoundedExecutionToolCallback(
                                cb, currentSecurityContext, stepCounter, 5, 2000, 5000, aiObservabilityService));
                    }
                }
                if (mcpCarrierClientService != null && mcpCarrierClientService.isEnabled()) {
                    List<ToolCallback> carrierTools = mcpCarrierClientService.getApprovedCarrierTools();
                    if (carrierTools != null && !carrierTools.isEmpty()) {
                        for (ToolCallback cb : carrierTools) {
                            activeCallbacks.add(new com.shopverse.aiservice.tool.BoundedExecutionToolCallback(
                                    cb, currentSecurityContext, stepCounter, 5, 2000, 5000, aiObservabilityService));
                        }
                    }
                }
                if (!activeCallbacks.isEmpty()) {
                    ChatClient.ChatClientRequestSpec nextSpec = promptSpec.toolCallbacks(activeCallbacks);
                    if (nextSpec != null) {
                        promptSpec = nextSpec;
                    }
                }
            }

            final ChatClient.ChatClientRequestSpec finalPromptSpec = promptSpec;

            assistantReply = aiResilienceService.executeWithResilience(
                    "customerChat",
                    () -> {
                        int attempt = attemptCount.incrementAndGet();
                        if (attempt > 1 && aiObservabilityService != null) {
                            aiObservabilityService.recordProviderRetry("CUSTOMER", null);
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
                                    aiObservabilityService.recordProviderSuccess("CUSTOMER", chatResponse, attemptSample);
                                }
                                return reply;
                            } else {
                                String reply = callSpec.content();
                                if (aiObservabilityService != null && attemptSample != null) {
                                    aiObservabilityService.recordProviderSuccessFallback("CUSTOMER", defaultModelName, attemptSample);
                                }
                                return reply;
                            }
                        } catch (Exception ex) {
                            if (aiObservabilityService != null && attemptSample != null) {
                                AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
                                aiObservabilityService.recordProviderFailure("CUSTOMER", defaultModelName, errorInfo.errorType().name(), attemptSample);
                            }
                            throw ex;
                        }
                    },
                    () -> {
                        if (aiObservabilityService != null) {
                            aiObservabilityService.recordError("CUSTOMER", "CIRCUIT_OPEN");
                        }
                        return "I am temporarily unavailable due to high demand. Please try again in a few moments, or explore our products directly in the catalog.";
                    }
            );
        } catch (Exception ex) {
            requestOutcome = "FAILURE";
            AiExceptionClassifier.AiErrorInfo errorInfo = AiExceptionClassifier.classify(ex);
            log.error("Failed to obtain response from AI provider for user [{}] conversation [{}]. Categorized as [{}]: {}",
                    userId, conversationId, errorInfo.errorType(), errorInfo.sanitizedLogMessage());

            if (attemptCount.get() == 0 && aiObservabilityService != null) {
                aiObservabilityService.recordError("CUSTOMER", errorInfo.errorType().name());
            }

            // Phase 7.3.5: Record failure outcome in ai_token_usage and reconcile quota
            if (aiUsageService != null) {
                aiUsageService.recordUsage(
                        userId, "CUSTOMER", conversationId, providerName,
                        defaultModelName, null, null, null,
                        "FAILURE", reservation);
                reservation = null;
            } else if (aiBudgetService != null && reservation != null) {
                aiBudgetService.releaseQuotaReservation(reservation);
                reservation = null;
            }

            // Short Transaction 2 (on failure): Record classified error message and FAILED status so turn is not lost
            Instant errorTurnCreatedAt = conversationTransactionService.recordAssistantTurn(
                    conversationId, userTurn.conversation(), errorInfo.userMessage(),
                    "FAILED", providerName, defaultModelName, null, null, null);
            if (conversationMemoryService != null) {
                conversationMemoryService.appendToCache(conversationId, userId,
                        new ConversationMessageDto("user", userMessageText, userTurn.userMessageCreatedAt()));
                conversationMemoryService.appendToCache(conversationId, userId,
                        new ConversationMessageDto("assistant", errorInfo.userMessage(), errorTurnCreatedAt));
            }

            if (fallbackEnabled) {
                if (aiObservabilityService != null && requestSample != null) {
                    aiObservabilityService.recordRequest("CUSTOMER", "FAILURE", requestSample);
                }
                return ChatResponse.of(conversationId, errorInfo.userMessage(), false, List.of());
            }
            if (aiObservabilityService != null && requestSample != null) {
                aiObservabilityService.recordRequest("CUSTOMER", "FAILURE", requestSample);
            }
            throw new AiProviderException(errorInfo.userMessage(), ex);
        }

        if (assistantReply == null || assistantReply.isBlank()) {
            assistantReply = "I am sorry, but I was unable to generate a response. Please try rephrasing your question.";
        }

        // Conversational Shopping: Collect products discovered by tools during this turn
        List<com.shopverse.aiservice.client.dto.ProductSummaryDto> foundSummaries =
                com.shopverse.aiservice.tool.customer.ProductSearchContextHolder.getAndClear();
        List<com.shopverse.aiservice.dto.ProductCardDto> productCards = new java.util.ArrayList<>();
        if (foundSummaries != null && !foundSummaries.isEmpty()) {
            for (var p : foundSummaries) {
                productCards.add(com.shopverse.aiservice.dto.ProductCardDto.fromSummary(p));
            }
        } else if (!previousHistory.isEmpty()) {
            // If user asked a follow-up referring to products from previous turns without a new search
            String lower = userMessageText.toLowerCase();
            if (lower.contains("this") || lower.contains("first") || lower.contains("second") ||
                    lower.contains("third") || lower.contains("option") || lower.contains("compare") ||
                    lower.contains("cart") || lower.contains("add") || lower.contains("buy") || lower.contains("price")) {
                for (int i = previousHistory.size() - 1; i >= 0; i--) {
                    var prev = previousHistory.get(i);
                    if ("assistant".equals(prev.role()) && prev.products() != null && !prev.products().isEmpty()) {
                        productCards.addAll(prev.products());
                        break;
                    }
                }
            }
        }

        String metadataJson = null;
        if (!productCards.isEmpty()) {
            try {
                metadataJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(productCards);
            } catch (Exception ex) {
                log.warn("Failed to serialize product cards to metadata JSON: {}", ex.getMessage());
            }
        }

        // Step 4 (Short Transaction): Persist outbound assistant message turn with status COMPLETED and metadata
        Instant assistantCreatedAt = conversationTransactionService.recordAssistantTurn(
                conversationId, userTurn.conversation(), assistantReply,
                "COMPLETED", providerName, capturedModel.get(),
                promptTokensRef.get(), completionTokensRef.get(), totalTokensRef.get(), metadataJson);

        // Phase 7.3.5: Record successful turn in ai_token_usage and reconcile quota
        if (aiUsageService != null) {
            aiUsageService.recordUsage(
                    userId, "CUSTOMER", conversationId, providerName,
                    capturedModel.get(), promptTokensRef.get(), completionTokensRef.get(), totalTokensRef.get(),
                    "SUCCESS", reservation);
            reservation = null;
        } else if (aiBudgetService != null && reservation != null) {
            aiBudgetService.releaseQuotaReservation(reservation);
            reservation = null;
        }

        // Phase 3: Record completed turns in Caffeine history cache
        if (conversationMemoryService != null) {
            conversationMemoryService.appendToCache(conversationId, userId,
                    new ConversationMessageDto("user", userMessageText, userTurn.userMessageCreatedAt()));
            conversationMemoryService.appendToCache(conversationId, userId,
                    new ConversationMessageDto("assistant", assistantReply, assistantCreatedAt, productCards));
        }

        // Store response in bounded cache with source citations and product cards
        ChatResponse response = ChatResponse.of(conversationId, assistantReply, false, ragResult.sourceCitations(), productCards);
        if (cache != null) {
            if (cacheKey == null) {
                cacheKey = generateCacheKey(userId, conversationId, userMessageText);
            }
            cache.put(cacheKey, response);
        }

        if (aiObservabilityService != null && requestSample != null) {
            aiObservabilityService.recordRequest("CUSTOMER", requestOutcome, requestSample);
        }

        return response;
        } finally {
            com.shopverse.aiservice.tool.customer.ProductSearchContextHolder.clear();
            if (reservation != null && aiBudgetService != null) {
                aiBudgetService.releaseQuotaReservation(reservation);
            }
        }
    }

    /**
     * Retrieves the latest active customer conversation for the authenticated user.
     * Restores conversation session and message history upon browser reload/reopen.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Optional<ConversationDetailDto> getActiveCustomerConversation(String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        List<Conversation> activeList = conversationRepository
                .findByUserIdAndAgentTypeAndIsActiveTrueOrderByUpdatedAtDesc(userId.trim(), AgentType.CUSTOMER);
        if (activeList.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(ConversationDetailDto.fromEntity(activeList.get(0)));
    }

    /**
     * Retrieves all active customer conversations for the authenticated user.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<ConversationDetailDto> getCustomerConversations(String userId) {
        if (userId == null || userId.isBlank()) {
            return List.of();
        }
        return conversationRepository
                .findByUserIdAndAgentTypeAndIsActiveTrueOrderByUpdatedAtDesc(userId.trim(), AgentType.CUSTOMER)
                .stream()
                .map(ConversationDetailDto::fromEntity)
                .toList();
    }

    /**
     * Retrieves a specific conversation with all message turns, strictly validating ownership.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ConversationDetailDto getConversationDetails(UUID conversationId, String userId) {
        if (conversationId == null) {
            throw new IllegalArgumentException("Conversation ID must not be null.");
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be blank.");
        }

        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));

        if (!userId.trim().equals(conversation.getUserId())) {
            log.warn("Access violation: User [{}] attempted to access conversation [{}] owned by [{}]",
                    userId, conversationId, conversation.getUserId());
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (conversation.getAgentType() != AgentType.CUSTOMER) {
            log.warn("Persona violation: User [{}] attempted to access non-customer conversation [{}] via customer endpoint",
                    userId, conversationId);
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (!conversation.isActive()) {
            log.warn("Access attempt on archived customer conversation [{}] by user [{}]", conversationId, userId);
            throw new ConversationNotFoundException(conversationId);
        }

        return ConversationDetailDto.fromEntity(conversation);
    }

    /**
     * Creates a new empty customer conversation session.
     */
    @org.springframework.transaction.annotation.Transactional
    public ConversationDetailDto createConversation(String userId, String title) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be blank.");
        }
        String resolvedTitle = (title != null && !title.isBlank()) ? title.trim() : "New Chat";
        if (resolvedTitle.length() > 255) {
            resolvedTitle = resolvedTitle.substring(0, 255);
        }
        Conversation conversation = new Conversation(userId.trim(), resolvedTitle, AgentType.CUSTOMER);
        conversation.setActive(true);
        Conversation saved = conversationRepository.save(conversation);
        log.info("Created new customer AI conversation [{}] with title [{}] for user [{}]",
                saved.getId(), saved.getTitle(), userId);
        return ConversationDetailDto.fromEntity(saved);
    }

    /**
     * Renames a customer conversation session, strictly verifying customer ownership.
     */
    @org.springframework.transaction.annotation.Transactional
    public ConversationDetailDto renameConversation(UUID conversationId, String userId, String newTitle) {
        if (conversationId == null) {
            throw new IllegalArgumentException("Conversation ID must not be null.");
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be blank.");
        }
        if (newTitle == null || newTitle.isBlank()) {
            throw new IllegalArgumentException("New title must not be blank.");
        }

        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));

        if (!userId.trim().equals(conversation.getUserId())) {
            log.warn("Access violation: User [{}] attempted to rename conversation [{}] owned by [{}]",
                    userId, conversationId, conversation.getUserId());
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (conversation.getAgentType() != AgentType.CUSTOMER) {
            log.warn("Persona violation: User [{}] attempted to rename non-customer conversation [{}] via customer endpoint",
                    userId, conversationId);
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (!conversation.isActive()) {
            log.warn("Attempted to rename archived conversation [{}] by user [{}]", conversationId, userId);
            throw new ConversationNotFoundException(conversationId);
        }

        String trimmed = newTitle.trim();
        if (trimmed.length() > 255) {
            trimmed = trimmed.substring(0, 255);
        }
        conversation.setTitle(trimmed);
        conversation.setUpdatedAt(Instant.now());
        Conversation saved = conversationRepository.save(conversation);
        log.info("Renamed customer AI conversation [{}] to [{}] for user [{}]",
                conversationId, trimmed, userId);
        return ConversationDetailDto.fromEntity(saved);
    }

    /**
     * Archives (soft-deletes) a customer conversation session, strictly verifying customer ownership.
     */
    @org.springframework.transaction.annotation.Transactional
    public void archiveConversation(UUID conversationId, String userId) {
        if (conversationId == null) {
            throw new IllegalArgumentException("Conversation ID must not be null.");
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("User ID must not be blank.");
        }

        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ConversationNotFoundException(conversationId));

        if (!userId.trim().equals(conversation.getUserId())) {
            log.warn("Access violation: User [{}] attempted to archive conversation [{}] owned by [{}]",
                    userId, conversationId, conversation.getUserId());
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (conversation.getAgentType() != AgentType.CUSTOMER) {
            log.warn("Persona violation: User [{}] attempted to archive non-customer conversation [{}] via customer endpoint",
                    userId, conversationId);
            throw new UnauthorizedConversationAccessException(conversationId);
        }

        if (!conversation.isActive()) {
            log.info("Conversation [{}] is already archived for user [{}]", conversationId, userId);
            return;
        }

        conversation.setActive(false);
        conversation.setUpdatedAt(Instant.now());
        conversationRepository.save(conversation);

        if (conversationMemoryService != null) {
            conversationMemoryService.invalidateHistory(conversationId, userId.trim(), AgentType.CUSTOMER);
        }

        log.info("Archived customer AI conversation [{}] for user [{}]", conversationId, userId);
    }

    private String generateCacheKey(String userId, UUID conversationId, String message) {
        return userId + ":" + conversationId + ":" + message.toLowerCase();
    }
}
