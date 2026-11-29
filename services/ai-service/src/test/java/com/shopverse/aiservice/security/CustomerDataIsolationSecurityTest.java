package com.shopverse.aiservice.security;

import com.shopverse.aiservice.client.OrderServiceClient;
import com.shopverse.aiservice.client.dto.OrderDetailsDto;
import com.shopverse.aiservice.dto.ConversationDetailDto;
import com.shopverse.aiservice.exception.UnauthorizedConversationAccessException;
import com.shopverse.aiservice.model.AgentType;
import com.shopverse.aiservice.model.Conversation;
import com.shopverse.aiservice.repository.ConversationRepository;
import com.shopverse.aiservice.service.ChatService;
import com.shopverse.aiservice.tool.customer.OrderLookupTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Focused Security & Customer Data Isolation Verification Test Suite.
 *
 * Verifies the key Phase 7.3.2 security invariants:
 * 1. Customer conversation retrieval strictly validates owner identity.
 * 2. Customer A cannot retrieve or tamper with Customer B's conversations.
 * 3. Customer assistant cannot access admin (ADMIN_OPS) conversations.
 * 4. Order lookup derives caller identity strictly from authenticated JWT, never AI/user arguments.
 * 5. Cross-customer order queries are blocked by downstream domain checks and local owner checks.
 * 6. Customer-facing responses never leak another customer's ID, email, or order metadata.
 */
@ExtendWith(MockitoExtension.class)
class CustomerDataIsolationSecurityTest {

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private OrderServiceClient orderServiceClient;

    private OrderLookupTool orderLookupTool;

    @BeforeEach
    void setUp() {
        orderLookupTool = new OrderLookupTool(orderServiceClient);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // =========================================================================
    // 1. Conversation Ownership Isolation
    // =========================================================================

    @Test
    @DisplayName("Boundary: Customer A can access their own active conversation")
    void customerA_canAccessOwnConversation_succeeds() {
        UUID conversationId = UUID.randomUUID();
        String customerA = "customer-A";

        Conversation conversation = new Conversation(customerA, "Customer A Shopping Chat", AgentType.CUSTOMER);
        conversation.setId(conversationId);

        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(conversation));

        ChatService minimalChatService = new ChatService(
                null, conversationRepository, null, null,
                null, null, null, null);

        ConversationDetailDto detail = minimalChatService.getConversationDetails(conversationId, customerA);

        assertThat(detail).isNotNull();
        assertThat(detail.id()).isEqualTo(conversationId);
        assertThat(detail.agentType()).isEqualTo("CUSTOMER");
    }

    @Test
    @DisplayName("Boundary: Customer A cannot access Customer B's conversation (throws UnauthorizedConversationAccessException)")
    void customerA_cannotAccessCustomerBConversation_throwsForbidden() {
        UUID conversationId = UUID.randomUUID();
        String customerA = "customer-A";
        String customerB = "customer-B";

        Conversation conversationB = new Conversation(customerB, "Customer B Private Chat", AgentType.CUSTOMER);
        conversationB.setId(conversationId);

        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(conversationB));

        ChatService minimalChatService = new ChatService(
                null, conversationRepository, null, null,
                null, null, null, null);

        assertThatThrownBy(() -> minimalChatService.getConversationDetails(conversationId, customerA))
                .isInstanceOf(UnauthorizedConversationAccessException.class);
    }

    @Test
    @DisplayName("Boundary: Customer A cannot access Admin Operations conversation (throws UnauthorizedConversationAccessException)")
    void customerA_cannotAccessAdminConversation_throwsForbidden() {
        UUID conversationId = UUID.randomUUID();
        String customerA = "customer-A";

        // Admin conversation even if userId matched
        Conversation adminConv = new Conversation(customerA, "Admin SRE Diagnostics", AgentType.ADMIN_OPS);
        adminConv.setId(conversationId);

        when(conversationRepository.findById(conversationId)).thenReturn(Optional.of(adminConv));

        ChatService minimalChatService = new ChatService(
                null, conversationRepository, null, null,
                null, null, null, null);

        assertThatThrownBy(() -> minimalChatService.getConversationDetails(conversationId, customerA))
                .isInstanceOf(UnauthorizedConversationAccessException.class);
    }

    // =========================================================================
    // 2. Customer Order Identity Binding & Downstream Isolation
    // =========================================================================

    @Test
    @DisplayName("Boundary: Order lookup uses authenticated JWT subject and forwards customer token downstream")
    void customerOrderLookup_usesAuthenticatedJwtSubject_notAiSuppliedUserId() {
        String authenticatedUserId = "42";
        String rawJwtToken = "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.authenticated-jwt-token";

        Jwt jwt = new Jwt(
                rawJwtToken,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", authenticatedUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        OrderDetailsDto expectedOrder = new OrderDetailsDto(
                "ORD-20261117-001",
                42L,
                "customer42@shopverse.com",
                BigDecimal.valueOf(149.99),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 17, 12, 0)
        );

        when(orderServiceClient.getOrderDetails(eq("ORD-20261117-001"), eq(rawJwtToken)))
                .thenReturn(Optional.of(expectedOrder));

        String result = orderLookupTool.lookupOrder("ORD-20261117-001");

        // Verifies orderServiceClient received the real JWT from SecurityContext
        verify(orderServiceClient).getOrderDetails("ORD-20261117-001", rawJwtToken);
        assertThat(result).contains("Order Summary:");
        assertThat(result).contains("Order Number: ORD-20261117-001");
        assertThat(result).contains("Status: CONFIRMED");
    }

    @Test
    @DisplayName("Boundary: Cross-customer order lookup rejected by downstream Order Service boundary (HTTP 403 / empty)")
    void crossCustomerOrderAccess_rejectedByDownstreamOwnershipBoundary() {
        String attackerUserId = "666";
        String attackerJwt = "attacker-jwt-token";

        Jwt jwt = new Jwt(
                attackerJwt,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", attackerUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        // Downstream OrderService rejects with 403 which OrderServiceClient maps to Optional.empty()
        when(orderServiceClient.getOrderDetails(eq("ORD-VICTIM-999"), eq(attackerJwt)))
                .thenReturn(Optional.empty());

        String result = orderLookupTool.lookupOrder("ORD-VICTIM-999");

        assertThat(result).isEqualTo("Order not found.");
    }

    @Test
    @DisplayName("Boundary: Defense-in-depth rejects order if downstream returned an order owned by different customer ID")
    void crossCustomerOrderAccess_mismatchedOwnerInDto_sanitizedResponse() {
        String authenticatedUserId = "42";
        String token = "jwt-cust-42";

        Jwt jwt = new Jwt(
                token,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", authenticatedUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        // Order belongs to user 999, not 42
        OrderDetailsDto victimOrder = new OrderDetailsDto(
                "ORD-VICTIM-999",
                999L,
                "victim@private.com",
                BigDecimal.valueOf(9999.00),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 17, 12, 0)
        );

        when(orderServiceClient.getOrderDetails(eq("ORD-VICTIM-999"), eq(token)))
                .thenReturn(Optional.of(victimOrder));

        String result = orderLookupTool.lookupOrder("ORD-VICTIM-999");

        // Must refuse and NEVER leak victim's email, name, or total
        assertThat(result).isEqualTo("Order not found or does not belong to you.");
        assertThat(result).doesNotContain("victim@private.com");
        assertThat(result).doesNotContain("9999.00");
    }

    @Test
    @DisplayName("Boundary: Unauthenticated caller cannot invoke order lookup tool")
    void unauthenticatedCaller_orderLookup_rejected() {
        SecurityContextHolder.clearContext();

        String result = orderLookupTool.lookupOrder("ORD-123");

        assertThat(result).isEqualTo("You must be signed in to check order status.");
    }

    @Test
    @DisplayName("Boundary: getMyRecentOrders strictly forwards authenticated caller's JWT and isolates customer scope")
    void getMyRecentOrders_strictlyScopedToAuthenticatedJwt() {
        String authenticatedUserId = "42";
        String token = "jwt-cust-42";

        Jwt jwt = new Jwt(
                token,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", authenticatedUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        when(orderServiceClient.getRecentOrders(eq(3), eq(token)))
                .thenReturn(Collections.emptyList());

        String result = orderLookupTool.getMyRecentOrders(null);

        verify(orderServiceClient).getRecentOrders(3, token);
        assertThat(result).isEqualTo("I couldn't find any orders on your account yet.");
    }

    @Test
    @DisplayName("Boundary: getMyOrderDetails rejects victim order and never leaks line items or prices")
    void getMyOrderDetails_crossCustomer_refusesAndSanitizes() {
        String authenticatedUserId = "42";
        String token = "jwt-cust-42";

        Jwt jwt = new Jwt(
                token,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", authenticatedUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        OrderDetailsDto victimOrder = new OrderDetailsDto(
                "ORD-VICTIM-SECRET",
                999L,
                "victim@private.com",
                BigDecimal.valueOf(9999.00),
                "USD",
                "CONFIRMED",
                LocalDateTime.of(2026, 11, 17, 12, 0)
        );

        when(orderServiceClient.getOrderDetails("ORD-VICTIM-SECRET", token))
                .thenReturn(Optional.of(victimOrder));

        String result = orderLookupTool.getMyOrderDetails("ORD-VICTIM-SECRET");

        assertThat(result).isEqualTo("I couldn't find that order in your account.");
        assertThat(result).doesNotContain("victim@private.com");
        assertThat(result).doesNotContain("9999.00");
    }

    @Test
    @DisplayName("Boundary: getMyOrderStatus rejects victim order and never leaks tracking details")
    void getMyOrderStatus_crossCustomer_refusesAndSanitizes() {
        String authenticatedUserId = "42";
        String token = "jwt-cust-42";

        Jwt jwt = new Jwt(
                token,
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                Map.of("sub", authenticatedUserId, "roles", List.of("ROLE_CUSTOMER"))
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));

        OrderDetailsDto victimOrder = new OrderDetailsDto(
                "ORD-VICTIM-SECRET",
                999L,
                "victim@private.com",
                BigDecimal.valueOf(9999.00),
                "USD",
                "SHIPPED",
                null,
                LocalDateTime.of(2026, 11, 17, 12, 0),
                Collections.emptyList(),
                "IN_TRANSIT",
                "FedEx",
                "TRACK-SECRET-999",
                LocalDateTime.now().plusDays(2)
        );

        when(orderServiceClient.getOrderDetails("ORD-VICTIM-SECRET", token))
                .thenReturn(Optional.of(victimOrder));

        String result = orderLookupTool.getMyOrderStatus("ORD-VICTIM-SECRET");

        assertThat(result).isEqualTo("I couldn't find that order in your account.");
        assertThat(result).doesNotContain("FedEx");
        assertThat(result).doesNotContain("TRACK-SECRET-999");
    }
}
