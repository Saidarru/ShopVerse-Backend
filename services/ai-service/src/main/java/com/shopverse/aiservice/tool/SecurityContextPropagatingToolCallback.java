package com.shopverse.aiservice.tool;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Delegating ToolCallback wrapper that propagates the authenticated caller's SecurityContext
 * across asynchronous, reactive, or worker thread pool boundaries during Spring AI tool execution.
 *
 * Guarantees that method-level @PreAuthorize("hasRole('ADMIN')") and other authorization
 * checks continue to execute authoritatively on the target tool bean without requiring
 * global thread-local inheritance (MODE_INHERITABLETHREADLOCAL).
 */
public class SecurityContextPropagatingToolCallback implements ToolCallback {

    private final ToolCallback delegate;
    private final SecurityContext securityContext;

    public SecurityContextPropagatingToolCallback(ToolCallback delegate, SecurityContext securityContext) {
        this.delegate = delegate;
        this.securityContext = securityContext;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public String call(String toolInput) {
        SecurityContext previousContext = SecurityContextHolder.getContext();
        try {
            if (securityContext != null) {
                SecurityContextHolder.setContext(securityContext);
            }
            return delegate.call(toolInput);
        } finally {
            SecurityContextHolder.setContext(previousContext);
        }
    }

    public ToolCallback getDelegate() {
        return delegate;
    }
}
