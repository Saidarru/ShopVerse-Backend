package com.shopverse.aiservice.tool.customer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class CustomerToolRegistryTest {

    @Mock
    private ProductSearchTool productSearchTool;

    @Mock
    private OrderLookupTool orderLookupTool;

    @Test
    @DisplayName("CustomerToolRegistry must hold only customer tools and zero admin tools")
    void customerRegistry_holdsOnlyCustomerTools() {
        CustomerToolRegistry registry = new CustomerToolRegistry(productSearchTool, orderLookupTool);

        List<Object> tools = registry.getTools();

        assertThat(tools).hasSize(2);
        assertThat(tools).containsExactly(productSearchTool, orderLookupTool);

        // Security assertion: verify no tool in registry is an administrative/diagnostic tool
        for (Object tool : tools) {
            assertThat(tool.getClass().getPackageName()).doesNotContain("admin");
            assertThat(tool.getClass().getSimpleName()).doesNotContain("Actuator");
            assertThat(tool.getClass().getSimpleName()).doesNotContain("Prometheus");
            assertThat(tool.getClass().getSimpleName()).doesNotContain("Database");
        }
    }
}
