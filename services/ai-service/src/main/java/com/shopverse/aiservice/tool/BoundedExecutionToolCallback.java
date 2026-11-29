package com.shopverse.aiservice.tool;

import com.shopverse.aiservice.observability.AiObservabilityService;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Enterprise ToolCallback wrapper enforcing bounded agent execution, memory safety,
 * and Micrometer observability.
 *
 * Guarantees that:
 * 1. Infinite agent tool execution loops are terminated after a configurable hard upper bound.
 * 2. Unusually large tool input strings are truncated to prevent memory bloat.
 * 3. Massive tool output strings are safely bounded before entering the LLM conversation context.
 * 4. Caller SecurityContext is propagated and reliably restored in a finally block.
 * 5. Downstream tool execution duration and invocation volume are recorded in Micrometer.
 */
public class BoundedExecutionToolCallback implements ToolCallback {

    private static final Logger log = LoggerFactory.getLogger(BoundedExecutionToolCallback.class);

    private final ToolCallback delegate;
    private final SecurityContext securityContext;
    private final AtomicInteger stepCounter;
    private final int maxSteps;
    private final int maxInputChars;
    private final int maxOutputChars;
    private final AiObservabilityService observabilityService;

    public BoundedExecutionToolCallback(
            ToolCallback delegate,
            SecurityContext securityContext,
            AtomicInteger stepCounter,
            int maxSteps,
            int maxInputChars,
            int maxOutputChars,
            AiObservabilityService observabilityService) {
        this.delegate = delegate;
        this.securityContext = securityContext;
        this.stepCounter = stepCounter != null ? stepCounter : new AtomicInteger(0);
        this.maxSteps = Math.max(1, maxSteps);
        this.maxInputChars = Math.max(10, maxInputChars);
        this.maxOutputChars = Math.max(20, maxOutputChars);
        this.observabilityService = observabilityService;
    }

    public BoundedExecutionToolCallback(
            ToolCallback delegate,
            SecurityContext securityContext,
            AtomicInteger stepCounter,
            int maxSteps,
            int maxInputChars,
            int maxOutputChars) {
        this(delegate, securityContext, stepCounter, maxSteps, maxInputChars, maxOutputChars, null);
    }

    public BoundedExecutionToolCallback(ToolCallback delegate, SecurityContext securityContext) {
        this(delegate, securityContext, new AtomicInteger(0), 5, 2000, 5000, null);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public String call(String toolInput) {
        String toolName = getToolDefinition() != null ? getToolDefinition().name() : "unknown-tool";
        Timer.Sample sample = observabilityService != null ? observabilityService.startTimer() : null;
        String outcome = "SUCCESS";

        try {
            // 1. Guard against infinite tool loops
            int currentStep = stepCounter.incrementAndGet();
            if (currentStep > maxSteps) {
                outcome = "BUDGET_EXCEEDED";
                log.warn("Tool loop execution cutoff: tool [{}] exceeded max allowed steps [{}] (current step: {})",
                        toolName, maxSteps, currentStep);
                return "Tool execution budget exceeded (" + maxSteps + " maximum steps allowed per request). Please synthesize your final response from facts already retrieved.";
            }

            // 2. Bound tool input size
            String effectiveInput = toolInput;
            if (effectiveInput != null && effectiveInput.length() > maxInputChars) {
                log.warn("Tool [{}] input truncated from {} to {} chars", toolName, effectiveInput.length(), maxInputChars);
                effectiveInput = effectiveInput.substring(0, maxInputChars);
            }

            // 3. Propagate SecurityContext and execute delegate cleanly
            SecurityContext previousContext = SecurityContextHolder.getContext();
            try {
                if (securityContext != null) {
                    SecurityContextHolder.setContext(securityContext);
                }

                String output = delegate.call(effectiveInput);

                // 4. Bound tool output size to prevent context overflow
                if (output != null && output.length() > maxOutputChars) {
                    log.warn("Tool [{}] output truncated from {} to {} chars to prevent context overflow",
                            toolName, output.length(), maxOutputChars);
                    return output.substring(0, maxOutputChars) + "\n... [Output truncated at " + maxOutputChars + " chars to preserve context limits]";
                }

                return output != null ? output : "";
            } catch (Exception ex) {
                outcome = "FAILURE";
                log.warn("Tool [{}] execution failed: {}", toolName, ex.getMessage());
                return "Tool execution error: " + (ex.getMessage() != null ? ex.getMessage() : "Unknown error");
            } finally {
                SecurityContextHolder.setContext(previousContext);
            }
        } finally {
            if (observabilityService != null && sample != null) {
                observabilityService.recordToolExecution(toolName, outcome, sample);
            }
        }
    }
}
