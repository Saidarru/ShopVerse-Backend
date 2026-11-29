package com.shopverse.aiservice.tool;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Bounded Execution Tool Callback Tests")
class BoundedExecutionToolCallbackTest {

    @Test
    @DisplayName("Should enforce hard cutoff when tool execution step limit is exceeded")
    void shouldEnforceHardStepLimitCutoff() {
        ToolCallback mockDelegate = mock(ToolCallback.class);
        ToolDefinition mockDef = mock(ToolDefinition.class);
        when(mockDef.name()).thenReturn("searchProducts");
        when(mockDelegate.getToolDefinition()).thenReturn(mockDef);
        when(mockDelegate.call(anyString())).thenReturn("Product found");

        AtomicInteger stepCounter = new AtomicInteger(0);
        BoundedExecutionToolCallback callback = new BoundedExecutionToolCallback(
                mockDelegate, null, stepCounter, 3, 1000, 2000);

        // Step 1: OK
        String out1 = callback.call("query 1");
        assertThat(out1).isEqualTo("Product found");

        // Step 2: OK
        String out2 = callback.call("query 2");
        assertThat(out2).isEqualTo("Product found");

        // Step 3: OK
        String out3 = callback.call("query 3");
        assertThat(out3).isEqualTo("Product found");

        // Step 4: Cutoff triggered!
        String out4 = callback.call("query 4");
        assertThat(out4).contains("Tool execution budget exceeded")
                .contains("3 maximum steps allowed");
    }

    @Test
    @DisplayName("Should truncate oversized tool input strings to prevent memory pressure")
    void shouldTruncateOversizedInput() {
        ToolCallback mockDelegate = mock(ToolCallback.class);
        ToolDefinition mockDef = mock(ToolDefinition.class);
        when(mockDef.name()).thenReturn("echoTool");
        when(mockDelegate.getToolDefinition()).thenReturn(mockDef);
        when(mockDelegate.call(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

        BoundedExecutionToolCallback callback = new BoundedExecutionToolCallback(
                mockDelegate, null, new AtomicInteger(0), 5, 20, 100);

        String giantInput = "A".repeat(100);
        String result = callback.call(giantInput);

        // Input was truncated to 20 chars
        assertThat(result).hasSize(20).isEqualTo("A".repeat(20));
    }

    @Test
    @DisplayName("Should truncate oversized tool output strings to prevent context overflow")
    void shouldTruncateOversizedOutput() {
        ToolCallback mockDelegate = mock(ToolCallback.class);
        ToolDefinition mockDef = mock(ToolDefinition.class);
        when(mockDef.name()).thenReturn("giantOutputTool");
        when(mockDelegate.getToolDefinition()).thenReturn(mockDef);
        when(mockDelegate.call(anyString())).thenReturn("B".repeat(500));

        BoundedExecutionToolCallback callback = new BoundedExecutionToolCallback(
                mockDelegate, null, new AtomicInteger(0), 5, 1000, 50);

        String result = callback.call("input");

        assertThat(result).startsWith("B".repeat(50))
                .contains("[Output truncated at 50 chars to preserve context limits]");
    }

    @Test
    @DisplayName("Should propagate SecurityContext and restore previous context in finally block")
    void shouldPropagateAndRestoreSecurityContext() {
        SecurityContext callerContext = new SecurityContextImpl(new TestingAuthenticationToken("customer-42", "n/a", "ROLE_USER"));
        SecurityContext initialContext = new SecurityContextImpl(new TestingAuthenticationToken("admin-1", "n/a", "ROLE_ADMIN"));

        SecurityContextHolder.setContext(initialContext);

        ToolCallback mockDelegate = mock(ToolCallback.class);
        ToolDefinition mockDef = mock(ToolDefinition.class);
        when(mockDef.name()).thenReturn("authCheckTool");
        when(mockDelegate.getToolDefinition()).thenReturn(mockDef);
        when(mockDelegate.call(anyString())).thenAnswer(invocation -> {
            // Inside the delegate execution, callerContext must be active
            return SecurityContextHolder.getContext().getAuthentication().getName();
        });

        BoundedExecutionToolCallback callback = new BoundedExecutionToolCallback(
                mockDelegate, callerContext, new AtomicInteger(0), 5, 1000, 1000);

        String returnedUser = callback.call("test");
        assertThat(returnedUser).isEqualTo("customer-42");

        // Outside delegate, previous context is guaranteed restored
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("admin-1");
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should contain tool exceptions and return clean error string without crashing")
    void shouldContainToolExceptions() {
        ToolCallback mockDelegate = mock(ToolCallback.class);
        ToolDefinition mockDef = mock(ToolDefinition.class);
        when(mockDef.name()).thenReturn("crashingTool");
        when(mockDelegate.getToolDefinition()).thenReturn(mockDef);
        when(mockDelegate.call(anyString())).thenThrow(new IllegalStateException("database connection timeout"));

        BoundedExecutionToolCallback callback = new BoundedExecutionToolCallback(
                mockDelegate, null, new AtomicInteger(0), 5, 1000, 1000);

        String errorOutput = callback.call("test");
        assertThat(errorOutput).contains("Tool execution error: database connection timeout");
    }
}
