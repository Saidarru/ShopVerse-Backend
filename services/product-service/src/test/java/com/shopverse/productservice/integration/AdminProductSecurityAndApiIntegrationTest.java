package com.shopverse.productservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.shopverse.productservice.dto.AdminStockAdjustmentRequest;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.entity.Product;
import com.shopverse.productservice.entity.ProductReservation;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.repository.AdminAuditLogRepository;
import com.shopverse.productservice.repository.ProductRepository;
import com.shopverse.productservice.repository.ProductReservationRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminProductSecurityAndApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductReservationRepository reservationRepository;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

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
    private String userToken;
    private String serviceToken;

    @BeforeEach
    void setUp() {
        adminToken = generateToken("1", "admin@shopverse.com", "ADMIN");
        userToken = generateToken("2", "customer@shopverse.com", "USER");
        serviceToken = generateToken("0", "order-service@internal.shopverse", "SERVICE");
    }

    @AfterEach
    void tearDown() {
        auditLogRepository.deleteAll();
        reservationRepository.deleteAll();
        productRepository.deleteAll();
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
    @DisplayName("Admin Product RBAC: Unauthenticated (401), USER (403), SERVICE (403) rejected on /api/v1/admin/products/**")
    void adminProductRbac() throws Exception {
        mockMvc.perform(get("/api/v1/admin/products"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/products").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/products").header("Authorization", "Bearer " + serviceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/products/metrics").header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/products/metrics").header("Authorization", "Bearer " + serviceToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin Product Filters, Metrics, Categories, Atomic Stock Adjustment & Immutable Audit Trail")
    void adminProductOperationsEndToEnd() throws Exception {
        // Create 3 products via Admin endpoint (records PRODUCT_CREATED audit logs)
        MvcResult resA = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProductCreateRequest(
                                "USB-C Hub", "Compact Hub", "HUB-001", new BigDecimal("49.99"), 5, "Accessories"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long hubId = ((Number) com.jayway.jsonpath.JsonPath.read(resA.getResponse().getContentAsString(), "$.id")).longValue();

        MvcResult resB = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProductCreateRequest(
                                "Studio Monitor", "4K Display", "MON-001", new BigDecimal("599.00"), 0, "Displays"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long monId = ((Number) com.jayway.jsonpath.JsonPath.read(resB.getResponse().getContentAsString(), "$.id")).longValue();

        MvcResult resC = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProductCreateRequest(
                                "Wireless Dock", "Fast Dock", "DOCK-001", new BigDecimal("129.00"), 25, "Accessories"))))
                .andExpect(status().isCreated())
                .andReturn();
        Long dockId = ((Number) com.jayway.jsonpath.JsonPath.read(resC.getResponse().getContentAsString(), "$.id")).longValue();

        // Mark Wireless Dock INACTIVE
        mockMvc.perform(patch("/api/v1/products/" + dockId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProductStatusUpdateRequest(ProductStatus.INACTIVE))))
                .andExpect(status().isOk());

        // Create an active reservation of 2 units on HUB-001
        Product hub = productRepository.findById(hubId).orElseThrow();
        reservationRepository.save(ProductReservation.create(
                "RES-ADM-1", "ORD-ADM-1", hub, 2, hub.getPrice(), hub.getName(), hub.getSku(),
                LocalDateTime.now().plusMinutes(15)));

        // Stock state filtering
        mockMvc.perform(get("/api/v1/admin/products")
                        .param("stockState", "LOW_STOCK")
                        .param("lowStockThreshold", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("HUB-001"));

        mockMvc.perform(get("/api/v1/admin/products")
                        .param("stockState", "OUT_OF_STOCK")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("MON-001"));

        // Metrics accuracy
        mockMvc.perform(get("/api/v1/admin/products/metrics")
                        .param("lowStockThreshold", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProducts").value(3))
                .andExpect(jsonPath("$.activeProducts").value(2))
                .andExpect(jsonPath("$.inactiveProducts").value(1))
                .andExpect(jsonPath("$.outOfStockProducts").value(1))
                .andExpect(jsonPath("$.lowStockProducts").value(1))
                .andExpect(jsonPath("$.totalUnitsInStock").value(30))
                .andExpect(jsonPath("$.distinctCategories").value(2))
                .andExpect(jsonPath("$.activeReservedUnits").value(2));

        // Category breakdown
        mockMvc.perform(get("/api/v1/admin/products/categories")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].category").value("Accessories"))
                .andExpect(jsonPath("$[0].totalCount").value(2))
                .andExpect(jsonPath("$[0].activeCount").value(1));

        // Negative stock adjustment rejected atomically with 409 Conflict
        mockMvc.perform(patch("/api/v1/admin/products/" + hubId + "/stock")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdminStockAdjustmentRequest(-10, "Shrinkage check"))))
                .andExpect(status().isConflict());
        assertThat(productRepository.findById(hubId).orElseThrow().getStockQuantity()).isEqualTo(5);

        // Positive stock adjustment succeeds & logs audit entry
        mockMvc.perform(patch("/api/v1/admin/products/" + monId + "/stock")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdminStockAdjustmentRequest(12, "Inbound PO-8821"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(12))
                .andExpect(jsonPath("$.modifiedBy").value("admin@shopverse.com"));

        // Audit log endpoint captures 3 creates + 1 status change + 1 stock adjustment = 5 events
        mockMvc.perform(get("/api/v1/admin/products/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));

        assertThat(auditLogRepository.count()).isEqualTo(5);
    }
}
