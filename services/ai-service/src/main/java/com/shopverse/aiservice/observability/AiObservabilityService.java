package com.shopverse.aiservice.observability;

import com.shopverse.aiservice.config.GeminiModelProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Production-grade AI Observability Service for ShopVerse AI Platform.
 *
 * Captures:
 * 1. Request counts and latency timers across customer and admin personas.
 * 2. Provider attempts, failures, and latency timers.
 * 3. Actual Google GenAI provider token usage (prompt, completion, total).
 * 4. RAG semantic search latency, chunk count distributions, and failure modes.
 * 5. ReAct tool execution latency and invocation counts.
 * 6. Model Context Protocol (MCP) request counts, outcomes, and durations.
 * 7. Normalized error categories.
 *
 * Invariants:
 * - Strictly bounded low-cardinality tags (no user IDs, conversation IDs, session IDs, prompts, or raw exceptions).
 * - Zero token fabrication: Missing or unavailable usage metadata does not generate estimated token metrics.
 * - Thread-safe, non-blocking execution using Micrometer meter registries.
 */
@Service
public class AiObservabilityService {

    private static final Logger log = LoggerFactory.getLogger(AiObservabilityService.class);

    public static final String METRIC_REQUESTS = "shopverse.ai.requests";
    public static final String METRIC_REQUEST_DURATION = "shopverse.ai.request.duration";
    public static final String METRIC_PROVIDER_REQUESTS = "shopverse.ai.provider.requests";
    public static final String METRIC_PROVIDER_RETRIES = "shopverse.ai.provider.retries";
    public static final String METRIC_PROVIDER_DURATION = "shopverse.ai.provider.duration";
    public static final String METRIC_TOKENS = "shopverse.ai.tokens";
    public static final String METRIC_ERRORS = "shopverse.ai.errors";
    public static final String METRIC_RAG_DURATION = "shopverse.ai.rag.duration";
    public static final String METRIC_RAG_CHUNKS = "shopverse.ai.rag.chunks";
    public static final String METRIC_TOOL_DURATION = "shopverse.ai.tool.duration";
    public static final String METRIC_TOOL_INVOCATIONS = "shopverse.ai.tool.invocations";
    public static final String METRIC_MCP_REQUESTS = "shopverse.ai.mcp.requests";
    public static final String METRIC_MCP_DURATION = "shopverse.ai.mcp.duration";

    private final MeterRegistry meterRegistry;
    private final String defaultModel;

    @org.springframework.beans.factory.annotation.Autowired
    public AiObservabilityService(
            MeterRegistry meterRegistry,
            ObjectProvider<GeminiModelProperties> modelPropertiesProvider,
            ObjectProvider<com.shopverse.aiservice.config.AiChatProperties> chatPropertiesProvider) {
        this.meterRegistry = Objects.requireNonNull(meterRegistry, "MeterRegistry must not be null");
        com.shopverse.aiservice.config.AiChatProperties chatProps = chatPropertiesProvider != null ? chatPropertiesProvider.getIfAvailable() : null;
        GeminiModelProperties props = modelPropertiesProvider != null ? modelPropertiesProvider.getIfAvailable() : null;
        if (chatProps != null && chatProps.getModel() != null && !chatProps.getModel().isBlank()) {
            this.defaultModel = chatProps.getModel();
        } else if (props != null && props.getChatModel() != null && !props.getChatModel().isBlank()) {
            this.defaultModel = props.getChatModel();
        } else {
            this.defaultModel = "gemini-3.5-flash-lite";
        }
        log.info("Initialized AiObservabilityService with default model [{}]", this.defaultModel);
    }

    public AiObservabilityService(
            MeterRegistry meterRegistry,
            ObjectProvider<GeminiModelProperties> modelPropertiesProvider) {
        this(meterRegistry, modelPropertiesProvider, nullChatProvider());
    }

    public AiObservabilityService(MeterRegistry meterRegistry) {
        this(meterRegistry, nullProvider(), nullChatProvider());
    }

    private static ObjectProvider<com.shopverse.aiservice.config.AiChatProperties> nullChatProvider() {
        return new ObjectProvider<>() {
            @Override
            public com.shopverse.aiservice.config.AiChatProperties getObject(Object... args) { return null; }
            @Override
            public com.shopverse.aiservice.config.AiChatProperties getIfAvailable() { return null; }
            @Override
            public com.shopverse.aiservice.config.AiChatProperties getIfUnique() { return null; }
            @Override
            public com.shopverse.aiservice.config.AiChatProperties getObject() { return null; }
        };
    }

    private static ObjectProvider<GeminiModelProperties> nullProvider() {
        return new ObjectProvider<>() {
            @Override
            public GeminiModelProperties getObject(Object... args) { return null; }
            @Override
            public GeminiModelProperties getIfAvailable() { return null; }
            @Override
            public GeminiModelProperties getIfUnique() { return null; }
            @Override
            public GeminiModelProperties getObject() { return null; }
        };
    }

    /**
     * Starts a timer sample for request, provider, RAG, tool, or MCP latency measurement.
     */
    public Timer.Sample startTimer() {
        return Timer.start(meterRegistry);
    }

    /**
     * Records a logical customer or admin AI request completion.
     */
    public void recordRequest(String agentType, String outcome, Timer.Sample sample) {
        String safeAgent = normalizeAgentType(agentType);
        String safeOutcome = normalizeOutcome(outcome);

        meterRegistry.counter(METRIC_REQUESTS,
                "agent_type", safeAgent,
                "outcome", safeOutcome
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_REQUEST_DURATION,
                    "agent_type", safeAgent,
                    "outcome", safeOutcome
            ));
        }
    }

    /**
     * Records a successful provider response, extracting actual token usage and model metadata.
     */
    public void recordProviderSuccess(String agentType, ChatResponse response, Timer.Sample sample) {
        String safeAgent = normalizeAgentType(agentType);
        String model = defaultModel;

        if (response != null && response.getMetadata() != null) {
            ChatResponseMetadata meta = response.getMetadata();
            if (meta.getModel() != null && !meta.getModel().isBlank()) {
                model = meta.getModel();
            }
            Usage usage = meta.getUsage();
            if (usage != null) {
                recordTokens(safeAgent, model, usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
            }
        }

        meterRegistry.counter(METRIC_PROVIDER_REQUESTS,
                "agent_type", safeAgent,
                "model", model,
                "outcome", "SUCCESS"
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_PROVIDER_DURATION,
                    "agent_type", safeAgent,
                    "model", model,
                    "outcome", "SUCCESS"
            ));
        }
    }

    /**
     * Records a successful provider call where structured usage metadata was unavailable.
     */
    public void recordProviderSuccessFallback(String agentType, String modelIdentifier, Timer.Sample sample) {
        String safeAgent = normalizeAgentType(agentType);
        String model = (modelIdentifier != null && !modelIdentifier.isBlank()) ? modelIdentifier : defaultModel;

        meterRegistry.counter(METRIC_PROVIDER_REQUESTS,
                "agent_type", safeAgent,
                "model", model,
                "outcome", "SUCCESS"
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_PROVIDER_DURATION,
                    "agent_type", safeAgent,
                    "model", model,
                    "outcome", "SUCCESS"
            ));
        }
    }

    /**
     * Records a failed provider attempt with categorized error type.
     */
    public void recordProviderFailure(String agentType, String modelIdentifier, String errorType, Timer.Sample sample) {
        String safeAgent = normalizeAgentType(agentType);
        String model = (modelIdentifier != null && !modelIdentifier.isBlank()) ? modelIdentifier : defaultModel;
        String safeError = (errorType != null && !errorType.isBlank()) ? errorType : "UNKNOWN_ERROR";

        meterRegistry.counter(METRIC_PROVIDER_REQUESTS,
                "agent_type", safeAgent,
                "model", model,
                "outcome", "FAILURE"
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_PROVIDER_DURATION,
                    "agent_type", safeAgent,
                    "model", model,
                    "outcome", "FAILURE"
            ));
        }

        recordError(safeAgent, safeError);
    }

    /**
     * Records an intermediate provider retry triggered by a transient failure.
     */
    public void recordProviderRetry(String agentType, String modelIdentifier) {
        String safeAgent = normalizeAgentType(agentType);
        String model = (modelIdentifier != null && !modelIdentifier.isBlank()) ? modelIdentifier : defaultModel;

        meterRegistry.counter(METRIC_PROVIDER_RETRIES,
                "agent_type", safeAgent,
                "model", model
        ).increment();
    }

    /**
     * Records provider-reported prompt, completion, and total tokens.
     * Zero-token or null values are omitted (no estimation).
     */
    public void recordTokens(String agentType, String model, Integer promptTokens, Integer completionTokens, Integer totalTokens) {
        String safeAgent = normalizeAgentType(agentType);
        String safeModel = (model != null && !model.isBlank()) ? model : defaultModel;

        if (promptTokens != null && promptTokens > 0) {
            meterRegistry.counter(METRIC_TOKENS,
                    "agent_type", safeAgent,
                    "model", safeModel,
                    "token_type", "PROMPT"
            ).increment(promptTokens);
        }

        if (completionTokens != null && completionTokens > 0) {
            meterRegistry.counter(METRIC_TOKENS,
                    "agent_type", safeAgent,
                    "model", safeModel,
                    "token_type", "COMPLETION"
            ).increment(completionTokens);
        }

        if (totalTokens != null && totalTokens > 0) {
            meterRegistry.counter(METRIC_TOKENS,
                    "agent_type", safeAgent,
                    "model", safeModel,
                    "token_type", "TOTAL"
            ).increment(totalTokens);
        }
    }

    /**
     * Records a normalized error count partitioned by agent persona and error type.
     */
    public void recordError(String agentType, String errorType) {
        String safeAgent = normalizeAgentType(agentType);
        String safeError = (errorType != null && !errorType.isBlank()) ? errorType : "GENERAL_FAILURE";

        meterRegistry.counter(METRIC_ERRORS,
                "agent_type", safeAgent,
                "error_type", safeError
        ).increment();
    }

    /**
     * Records RAG semantic vector retrieval latency and retrieved knowledge chunk counts.
     */
    public void recordRagRetrieval(String outcome, int chunkCount, Timer.Sample sample) {
        String safeOutcome = normalizeOutcome(outcome);

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_RAG_DURATION,
                    "outcome", safeOutcome
            ));
        }

        if (chunkCount >= 0) {
            DistributionSummary.builder(METRIC_RAG_CHUNKS)
                    .description("Distribution of retrieved RAG knowledge chunks per query")
                    .baseUnit("chunks")
                    .register(meterRegistry)
                    .record(chunkCount);
        }
    }

    /**
     * Records tool execution duration and invocation volume.
     */
    public void recordToolExecution(String toolName, String outcome, Timer.Sample sample) {
        String safeTool = (toolName != null && !toolName.isBlank()) ? toolName : "unknown_tool";
        String safeOutcome = normalizeOutcome(outcome);

        meterRegistry.counter(METRIC_TOOL_INVOCATIONS,
                "tool", safeTool,
                "outcome", safeOutcome
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_TOOL_DURATION,
                    "tool", safeTool,
                    "outcome", safeOutcome
            ));
        }
    }

    /**
     * Records Model Context Protocol (MCP) Streamable HTTP requests and latency.
     */
    public void recordMcpRequest(String endpoint, String method, String outcome, Timer.Sample sample) {
        String safeEndpoint = (endpoint != null && !endpoint.isBlank()) ? endpoint.toUpperCase() : "CUSTOMER";
        String safeMethod = (method != null && !method.isBlank()) ? method.toUpperCase() : "UNKNOWN";
        String safeOutcome = normalizeOutcome(outcome);

        meterRegistry.counter(METRIC_MCP_REQUESTS,
                "endpoint", safeEndpoint,
                "method", safeMethod,
                "outcome", safeOutcome
        ).increment();

        if (sample != null) {
            sample.stop(meterRegistry.timer(METRIC_MCP_DURATION,
                    "endpoint", safeEndpoint,
                    "outcome", safeOutcome
            ));
        }
    }

    public MeterRegistry getMeterRegistry() {
        return meterRegistry;
    }

    public String getDefaultModel() {
        return defaultModel;
    }

    private String normalizeAgentType(String agentType) {
        if (agentType == null || agentType.isBlank()) {
            return "CUSTOMER";
        }
        String upper = agentType.trim().toUpperCase();
        return upper.contains("ADMIN") ? "ADMIN_OPS" : "CUSTOMER";
    }

    private String normalizeOutcome(String outcome) {
        if (outcome == null || outcome.isBlank()) {
            return "SUCCESS";
        }
        return outcome.trim().toUpperCase();
    }
}
