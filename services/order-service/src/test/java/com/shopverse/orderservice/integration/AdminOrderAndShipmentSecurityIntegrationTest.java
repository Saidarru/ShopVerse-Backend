package com.shopverse.orderservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.shopverse.orderservice.client.PaymentServiceClient;
import com.shopverse.orderservice.client.dto.PaymentResponseDto;
import com.shopverse.orderservice.controller.OrderController;
import com.shopverse.orderservice.dto.AdminReasonRequest;
import com.shopverse.orderservice.dto.PaymentCallbackRequest;
import com.shopverse.orderservice.entity.Order;
import com.shopverse.orderservice.entity.OrderItem;
import com.shopverse.orderservice.entity.OrderRefundOutbox;
import com.shopverse.orderservice.entity.OrderSaga;
import com.shopverse.orderservice.entity.OrderStatus;
import com.shopverse.orderservice.entity.SagaState;
import com.shopverse.orderservice.exception.OrderAccessDeniedException;
import com.shopverse.orderservice.repository.AdminAuditLogRepository;
import com.shopverse.orderservice.repository.OrderRefundOutboxRepository;
import com.shopverse.orderservice.repository.OrderRepository;
import com.shopverse.orderservice.repository.OrderSagaRepository;
import com.shopverse.orderservice.service.OrderService;
import com.shopverse.orderservice.shipment.dto.IngestTrackingEventRequest;
import com.shopverse.orderservice.shipment.entity.Shipment;
import com.shopverse.orderservice.shipment.entity.ShipmentStatus;
import com.shopverse.orderservice.shipment.repository.ShipmentRepository;
import com.shopverse.orderservice.shipment.repository.ShipmentTrackingEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminOrderAndShipmentSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderSagaRepository orderSagaRepository;

    @Autowired
    private OrderRefundOutboxRepository refundOutboxRepository;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private ShipmentTrackingEventRepository trackingEventRepository;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @MockitoBean
    private PaymentServiceClient paymentServiceClient;

    @Autowired
    private RSAPublicKey rsaPublicKey;

    private static final String TEST_PRIVATE_KEY_PEM = "-----BEGIN PRIVATE KEY-----\n" +
            "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQCEvekBRIkYkw+j\n" +
            "SLUf8Q5FsXR/H9uYc3UmTaI0MeRsJvCYtq3glRShUE/h5Qw4SPK0Vfly7HBwGZtG\n" +
            "Km9npTjONOQwRV4EeHEqaj+EzZBLLpNfridMk/myo/kuiNbFi8ohQ2PUu3wxcsnG\n" +
            "g0DH5xN4qmTUhm9brYbZ47wS3AukYtbOGr2oiDAwP0frHkVm2h9em+8IV/Tr2fdn\n" +
            "+EnMa+h6E4iSEI+KzxBLWZY3cIwEv0rYb+XOHh7XDtiST/8Eqkz9NDaio2iW5YOm\n" +
            "34JbTZyFKxoUhutmhIQubxABsj3vR+kEuWIFEMe1qB8O6P8lHYTd3JtF+BaMFgKE\n" +
            "mbl5EK2BAgMBAAECggEAC1YxUMyGxWik5qH6ZxeWK5VV4NgKkAT3Ub3CX0EOFD8I\n" +
            "oBBE/hfZXtQOOHmQfzuar9RiZSJkkWxcbqQH5vMNTI4nmWhJOOpE5vWTRm8sdkFM\n" +
            "cJjd7hw6sHsw2DyzVASF7yyTWXsoJox6R1gVF6WIbA8oZJ61IsApktEQck9k9qVj\n" +
            "W6gUTX1pC2XvLbPMEXT6l6qQ1HKKp5a84BG8/Z6SPN9CT/gi8sIA9lDiqNFYVZQZ\n" +
            "3tB7o/ZKCrRh+9KDpw4pVlbAYyrPjmJVVNJKOZuUqC5z9zTVc0voLnsB5qdmAOdH\n" +
            "s6feBFhSy8HA5PBIid/0yLZi32drdt4yMWOgDT53uQKBgQC1sy0feKZPBHNnRPdF\n" +
            "vc8qBzKwo2INMvY6liihy6Dtm5jis1kyK1J4r9wiyT+TyfTcWEJosR3UO27Kc1S6\n" +
            "yh/e53S2PSLJxPVnZibrphf76iIQkCXgTaj9QQNQRFDp0TDITtwQ+nH8N5MIUaAU\n" +
            "88V8EUAWzzk8XJFugD34Qs1SqQKBgQC7BaynriBAvMqztg2UN2ZCl3Qytqdy4/w2\n" +
            "8r+ju64nkCujkSLLiv83Be88dK4c1yvPR6tveXmE6wp2D+k36Rz3oT0MDgUW8P+5\n" +
            "xbcYKW6sUdO0t7wPX5Mbp5Z8Iz9TqGTje15URgA9DMySBcEAGAoqDelTDE5a1qjC\n" +
            "e5IfW5KjGQKBgQC0vZnqD1KnkU7Wb/Tki+3R6b0TlkJHzOS/3HRolSzsjnWjNDJK\n" +
            "xGtSH+UDOVsjwKXwtV7B00VPwxrvCZBECiFv0p73VJMRT/motCWNDPgYn4rpHOqA\n" +
            "V9/8o7oPExXFsFAtQLyJqwbNk96PTNrHXMGaK3Kr/c/6aj5ERA7gsFqbmQKBgF19\n" +
            "W67Cy5qxBX9KnYUfIH5faZXEWvaC41ywgn4d3tQmLLpqXgNz61qdG9eT2EnQgjTu\n" +
            "9dMW3VlFiYg1MfdiD7n2Hyc8huzN8nfyTzHD3HBFw1fOlTL2KvqjDwXlNM3kGvLg\n" +
            "g+oKyCm8kTLZr34Vhlc5dw6t0ylzrw7xaL1GMIpZAoGAdimrTmEU4T6SAcVpgUXS\n" +
            "gZapKQfkf9qOgwK6jn8MI9C/aGPQGdE+iF+RmKS0+astaMdGAY2Uv/vQCCSIJVNf\n" +
            "yeIfsP7LOE9sjIjklN/dtLcnGM/29c1nsiGjmgt7+d/aMBDReKEvWLtOReKttvRA\n" +
            "gEBARXaW4N9wh3Fm5XcUa8I=\n" +
            "-----END PRIVATE KEY-----";

    private String adminToken;
    private String customerToken;
    private String serviceToken;

    @BeforeEach
    void setUp() {
        adminToken = generateToken("1", "admin@shopverse.com", "ADMIN");
        customerToken = generateToken("100", "buyer@shopverse.com", "USER");
        serviceToken = generateToken("0", "internal@shopverse.com", "SERVICE");
    }

    @AfterEach
    void tearDown() {
        auditLogRepository.deleteAll();
        trackingEventRepository.deleteAll();
        shipmentRepository.deleteAll();
        refundOutboxRepository.deleteAll();
        orderSagaRepository.deleteAll();
        orderRepository.deleteAll();
    }

    private String generateToken(String subject, String email, String role) {
        try {
            Instant now = Instant.now();
            byte[] privBytes = Base64.getDecoder().decode(
                    TEST_PRIVATE_KEY_PEM
                            .replace("-----BEGIN PRIVATE KEY-----", "")
                            .replace("-----END PRIVATE KEY-----", "")
                            .replaceAll("\\s+", ""));
            RSAPrivateKey privateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(privBytes));
            RSAKey rsaKey = new RSAKey.Builder(rsaPublicKey).privateKey(privateKey).keyID("shopverse-key-1").build();
            JWKSource<SecurityContext> jwks = new ImmutableJWKSet<>(new JWKSet(rsaKey));
            NimbusJwtEncoder encoder = new NimbusJwtEncoder(jwks);

            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer("shopverse-user-service")
                    .audience(List.of("shopverse-services"))
                    .issuedAt(now)
                    .expiresAt(now.plusSeconds(900))
                    .subject(subject)
                    .claim("email", email)
                    .claim("role", role)
                    .claim("roles", List.of("ROLE_" + role))
                    .build();

            JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("shopverse-key-1").build();
            return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate test token", e);
        }
    }

    @Test
    @DisplayName("Security Fix: OrderController internal key verification fails closed when key config is blank")
    void orderControllerInternalKeyFailsClosedWhenUnconfigured() {
        OrderController controller = new OrderController(mock(OrderService.class), "");

        PaymentCallbackRequest request = new PaymentCallbackRequest(
                "ORD-SEC-1", "PAY-SEC-1", "SUCCESS", "txn-1", null
        );

        assertThatThrownBy(() -> controller.handlePaymentCallback("ORD-SEC-1", "any-key", request))
                .isInstanceOf(OrderAccessDeniedException.class)
                .hasMessageContaining("not configured");
    }

    @Test
    @DisplayName("Security Fix & RBAC: Customer & SERVICE blocked from shipment tracking ingestion and /api/v1/admin/**")
    void shipmentIngestionAndAdminEndpointsRejectNonAdmin() throws Exception {
        IngestTrackingEventRequest eventReq = new IngestTrackingEventRequest(
                "EVT-UNAUTH-1", ShipmentStatus.IN_TRANSIT, LocalDateTime.now(), "FEDEX", "Hub", "In transit"
        );

        mockMvc.perform(post("/api/v1/shipments/TRK-999/events")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(eventReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/shipments/TRK-999/events")
                        .header("Authorization", "Bearer " + serviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(eventReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/orders"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/orders").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/orders").header("Authorization", "Bearer " + serviceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/shipments").header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/shipments").header("Authorization", "Bearer " + serviceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin Orders, Currency-Grouped Metrics, Stuck Sagas, Idempotent Refund Retry & Shipments Audit")
    void adminOrdersAndShipmentsOperationsEndToEnd() throws Exception {
        Order usdOrder = Order.create(
                "ORD-ADM-USD-1", "idem-usd-1", "fp-usd-1", 100L, "buyer@shopverse.com",
                new BigDecimal("250.00"), "USD", "100 Market St, NY", "100 Market St, NY",
                10L, 10L, "{\"city\":\"New York\"}", "{\"city\":\"New York\"}",
                OrderStatus.CONFIRMED, "SYSTEM"
        );
        usdOrder.setPaymentId("PAY-USD-1");
        usdOrder.addItem(OrderItem.create("RES-USD-1", 501L, "Pro Monitor", "SKU-501", new BigDecimal("250.00"), 1, new BigDecimal("250.00")));
        Order savedUsd = orderRepository.save(usdOrder);

        Order inrOrder = Order.create(
                "ORD-ADM-INR-1", "idem-inr-1", "fp-inr-1", 101L, "india@shopverse.com",
                new BigDecimal("4999.00"), "INR", "MG Road, Bengaluru", "MG Road, Bengaluru",
                11L, 11L, "{\"city\":\"Bengaluru\"}", "{\"city\":\"Bengaluru\"}",
                OrderStatus.CANCELLED, "SYSTEM"
        );
        inrOrder.setPaymentId("PAY-INR-1");
        orderRepository.save(inrOrder);

        OrderSaga stuckSaga = OrderSaga.create(
                "SAGA-STUCK-1", "ORD-ADM-INR-1", 101L, "idem-inr-1", "fp-inr-1", "{}"
        );
        stuckSaga.transition(SagaState.COMPENSATION_FAILED, "Inventory release timed out");
        orderSagaRepository.save(stuckSaga);

        OrderRefundOutbox failedOutbox = OrderRefundOutbox.create(
                "ORD-ADM-INR-1", "PAY-INR-1", "REFUND-ORD-ADM-INR-1-PAY-INR-1",
                new BigDecimal("4999.00"), "INR", "Cancelled order refund"
        );
        for (int i = 0; i < 10; i++) {
            failedOutbox.recordFailure("Gateway 503", 5);
        }
        OrderRefundOutbox savedOutbox = refundOutboxRepository.save(failedOutbox);

        Shipment shipment = Shipment.create(
                "SHP-ADM-1", savedUsd.getId(), "ORD-ADM-USD-1", 100L,
                "FEDEX", "TRK-ADM-100", "Buyer", "100 Market St, NY", LocalDateTime.now().plusDays(2)
        );
        shipmentRepository.save(shipment);

        // 1. Admin Order search & detail
        mockMvc.perform(get("/api/v1/admin/orders")
                        .param("q", "ORD-ADM-USD-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/admin/orders/ORD-ADM-USD-1")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.orderNumber").value("ORD-ADM-USD-1"))
                .andExpect(jsonPath("$.shipment.trackingNumber").value("TRK-ADM-100"));

        // 2. Metrics separate INR and USD properly instead of summing heterogeneous currencies
        mockMvc.perform(get("/api/v1/admin/orders/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOrders").value(2))
                .andExpect(jsonPath("$.confirmedOrders").value(1))
                .andExpect(jsonPath("$.cancelledOrders").value(1))
                .andExpect(jsonPath("$.stuckSagaCount").value(1))
                .andExpect(jsonPath("$.failedRefundCount").value(1))
                .andExpect(jsonPath("$.revenueByCurrency.length()").value(2));

        // 3. Stuck sagas & failed refunds listing
        mockMvc.perform(get("/api/v1/admin/orders/sagas/stuck")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].state").value("COMPENSATION_FAILED"));

        mockMvc.perform(get("/api/v1/admin/orders/refunds/failed")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // 4. Idempotent failed refund manual retry + duplicate retry blocked with 409
        when(paymentServiceClient.executeInternalRefund(
                eq("PAY-INR-1"), eq("REFUND-ORD-ADM-INR-1-PAY-INR-1"), eq("ORD-ADM-INR-1"),
                eq(new BigDecimal("4999.00")), eq("INR"), eq("Operator manual recovery")))
                .thenReturn(new PaymentResponseDto(
                        "PAY-INR-1", "ORD-ADM-INR-1", 101L, new BigDecimal("4999.00"),
                        "INR", "REFUNDED", "RAZORPAY", "RFND-99", null
                ));

        mockMvc.perform(post("/api/v1/admin/orders/refunds/" + savedOutbox.getId() + "/retry")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdminReasonRequest("Operator manual recovery"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));

        // Second retry must NOT call payment-service again; returns 409 Conflict
        mockMvc.perform(post("/api/v1/admin/orders/refunds/" + savedOutbox.getId() + "/retry")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdminReasonRequest("Duplicate click"))))
                .andExpect(status().isConflict());

        verify(paymentServiceClient, times(1)).executeInternalRefund(
                eq("PAY-INR-1"), eq("REFUND-ORD-ADM-INR-1-PAY-INR-1"), eq("ORD-ADM-INR-1"),
                eq(new BigDecimal("4999.00")), eq("INR"), eq("Operator manual recovery")
        );

        // 5. Admin Shipment endpoints + tracking ingestion recording SHIPMENT audit log
        mockMvc.perform(get("/api/v1/admin/shipments/metrics")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalShipments").value(1))
                .andExpect(jsonPath("$.countByCarrier.FEDEX").value(1));

        IngestTrackingEventRequest pickupEvent = new IngestTrackingEventRequest(
                "EVT-ADM-1", ShipmentStatus.READY_FOR_PICKUP, LocalDateTime.now(), "FEDEX",
                "NYC Facility", "Ready for carrier pickup"
        );
        mockMvc.perform(post("/api/v1/admin/shipments/TRK-ADM-100/events")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(pickupEvent)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processingStatus").value("PROCESSED"));

        // Audit logs captured both ORDER (refund retry) and SHIPMENT (tracking event)
        mockMvc.perform(get("/api/v1/admin/orders/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/v1/admin/shipments/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].domain").value("SHIPMENT"));
    }
}
