package com.shopverse.aiservice.tool.customer;

import com.shopverse.aiservice.tool.BoundedExecutionToolCallback;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registry providing the strictly isolated list of customer-facing tools.
 * Guaranteed to NEVER include administrative or operational diagnostics tools.
 * Bounded with maximum execution steps and payload bounds (Phase 7.1).
 */
@Component
public class CustomerToolRegistry {

    private final ProductSearchTool productSearchTool;
    private final OrderLookupTool orderLookupTool;
    private final int maxExecutionSteps;
    private final int maxInputChars;
    private final int maxOutputChars;

    @org.springframework.beans.factory.annotation.Autowired
    public CustomerToolRegistry(
            ProductSearchTool productSearchTool,
            OrderLookupTool orderLookupTool,
            @Value("${shopverse.ai.tools.max-execution-steps:5}") int maxExecutionSteps,
            @Value("${shopverse.ai.tools.max-input-chars:2000}") int maxInputChars,
            @Value("${shopverse.ai.tools.max-output-chars:5000}") int maxOutputChars) {
        this.productSearchTool = productSearchTool;
        this.orderLookupTool = orderLookupTool;
        this.maxExecutionSteps = Math.max(1, maxExecutionSteps);
        this.maxInputChars = Math.max(10, maxInputChars);
        this.maxOutputChars = Math.max(20, maxOutputChars);
    }

    public CustomerToolRegistry(ProductSearchTool productSearchTool, OrderLookupTool orderLookupTool) {
        this(productSearchTool, orderLookupTool, 5, 2000, 5000);
    }

    public List<Object> getTools() {
        return List.of(productSearchTool, orderLookupTool);
    }

    /**
     * Resolves customer tools into Spring AI ToolCallbacks wrapped with caller's SecurityContext
     * and bounded with per-request step counting and payload truncation.
     */
    public ToolCallback[] getSecuredToolCallbacks(SecurityContext securityContext, AtomicInteger stepCounter) {
        ToolCallback[] rawCallbacks = MethodToolCallbackProvider.builder()
                .toolObjects(productSearchTool, orderLookupTool)
                .build()
                .getToolCallbacks();

        ToolCallback[] securedCallbacks = new ToolCallback[rawCallbacks.length];
        for (int i = 0; i < rawCallbacks.length; i++) {
            securedCallbacks[i] = new BoundedExecutionToolCallback(
                    rawCallbacks[i], securityContext, stepCounter, maxExecutionSteps, maxInputChars, maxOutputChars);
        }
        return securedCallbacks;
    }

    public ToolCallback[] getSecuredToolCallbacks(SecurityContext securityContext) {
        return getSecuredToolCallbacks(securityContext, new AtomicInteger(0));
    }

    /**
     * Resolves raw customer tool callbacks for server registration at application startup.
     */
    public ToolCallback[] getToolCallbacksForRegistration() {
        return MethodToolCallbackProvider.builder()
                .toolObjects(productSearchTool, orderLookupTool)
                .build()
                .getToolCallbacks();
    }
}

