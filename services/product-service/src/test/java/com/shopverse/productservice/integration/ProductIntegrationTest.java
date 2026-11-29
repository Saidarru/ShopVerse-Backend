package com.shopverse.productservice.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.shopverse.productservice.dto.BatchProductRequest;
import com.shopverse.productservice.dto.ProductCreateRequest;
import com.shopverse.productservice.dto.ProductStatusUpdateRequest;
import com.shopverse.productservice.dto.ProductUpdateRequest;
import com.shopverse.productservice.entity.ProductStatus;
import com.shopverse.productservice.repository.ProductRepository;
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
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private ProductRepository productRepository;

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

    @BeforeEach
    void setUp() {
        adminToken = generateToken("1", "admin@shopverse.com", "ADMIN");
        userToken = generateToken("2", "customer@shopverse.com", "USER");
    }

    @AfterEach
    void tearDown() {
        productRepository.deleteAll();
    }

    private String generateToken(String subject, String email, String role) {
        try {
            Instant now = Instant.now();
            Instant expiresAt = now.plusSeconds(900);

            byte[] privBytes = Base64.getDecoder().decode(
                    TEST_PRIVATE_KEY_PEM
                            .replace("-----BEGIN PRIVATE KEY-----", "")
                            .replace("-----END PRIVATE KEY-----", "")
                            .replaceAll("\\s+", ""));
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(privBytes);
            RSAPrivateKey privateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(spec);

            RSAKey rsaKey = new RSAKey.Builder(rsaPublicKey)
                    .privateKey(privateKey)
                    .keyID("shopverse-key-1")
                    .build();
            JWKSource<SecurityContext> jwks = new ImmutableJWKSet<>(new JWKSet(rsaKey));
            NimbusJwtEncoder encoder = new NimbusJwtEncoder(jwks);

            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer("shopverse-user-service")
                    .audience(List.of("shopverse-services"))
                    .issuedAt(now)
                    .expiresAt(expiresAt)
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
    @DisplayName("End-to-End: Admin creates product, public reads by ID & SKU without auth")
    void createAndRetrieveProduct_EndToEnd() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Sony WH-1000XM5",
                "Industry leading noise cancelling headphones",
                "SONY-WH-1000XM5",
                new BigDecimal("399.99"),
                20,
                "Audio"
        );

        // 1. Create product as ADMIN
        MvcResult createResult = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.sku").value("SONY-WH-1000XM5"))
                .andExpect(jsonPath("$.price").value(399.99))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.modifiedBy").value("admin@shopverse.com"))
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(createResult.getResponse().getContentAsString(), "$.id");
        Long productId = idNumber.longValue();

        // 2. Public read by ID without token
        mockMvc.perform(get("/api/v1/products/" + productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(productId))
                .andExpect(jsonPath("$.name").value("Sony WH-1000XM5"))
                .andExpect(jsonPath("$.category").value("Audio"));

        // 3. Public read by SKU without token
        mockMvc.perform(get("/api/v1/products/sku/SONY-WH-1000XM5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("SONY-WH-1000XM5"));
    }

    @Test
    @DisplayName("End-to-End: Public catalogue excludes inactive items, but admin can see all")
    void publicCatalogue_ExcludesInactiveProducts() throws Exception {
        ProductCreateRequest activeItem = new ProductCreateRequest(
                "Active Mouse", null, "MOUSE-ACTIVE", new BigDecimal("25.00"), 10, "Accessories"
        );
        ProductCreateRequest inactiveItem = new ProductCreateRequest(
                "Discontinued Mouse", null, "MOUSE-INACTIVE", new BigDecimal("15.00"), 0, "Accessories"
        );

        MvcResult r1 = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(activeItem)))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult r2 = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(inactiveItem)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(r2.getResponse().getContentAsString(), "$.id");
        Long inactiveId = idNumber.longValue();

        // Deactivate second product
        mockMvc.perform(delete("/api/v1/products/" + inactiveId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // 1. Public user query (without token) only gets ACTIVE products
        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("MOUSE-ACTIVE"));

        // 2. Admin user query sees all products
        mockMvc.perform(get("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("End-to-End: Duplicate SKU creation returns 409 Conflict")
    void duplicateSku_Returns409Conflict() throws Exception {
        ProductCreateRequest item1 = new ProductCreateRequest(
                "Item One", null, "DUPLICATE-SKU-TEST", new BigDecimal("10.00"), 5, "Test"
        );
        ProductCreateRequest item2 = new ProductCreateRequest(
                "Item Two", null, "DUPLICATE-SKU-TEST", new BigDecimal("20.00"), 5, "Test"
        );

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(item1)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(item2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    @DisplayName("End-to-End: Admin updates product fields and transitions status")
    void updateAndStatusTransition_EndToEnd() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Tablet", "Original Description", "TABLET-001", new BigDecimal("499.99"), 15, "Electronics"
        );

        MvcResult createResult = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        Number idNumber = com.jayway.jsonpath.JsonPath.read(createResult.getResponse().getContentAsString(), "$.id");
        Long id = idNumber.longValue();

        // 1. Update product details
        ProductUpdateRequest updateRequest = new ProductUpdateRequest(
                "Tablet Pro", "Updated Description", new BigDecimal("549.99"), 12, "Tablets"
        );
        mockMvc.perform(put("/api/v1/products/" + id)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tablet Pro"))
                .andExpect(jsonPath("$.price").value(549.99))
                .andExpect(jsonPath("$.category").value("Tablets"));

        // 2. Transition status to INACTIVE
        ProductStatusUpdateRequest statusUpdate = new ProductStatusUpdateRequest(ProductStatus.INACTIVE);
        mockMvc.perform(patch("/api/v1/products/" + id + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(statusUpdate)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // 3. Soft-delete (deactivate)
        mockMvc.perform(delete("/api/v1/products/" + id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        var dbProduct = productRepository.findById(id);
        assertThat(dbProduct).isPresent();
        assertThat(dbProduct.get().getStatus()).isEqualTo(ProductStatus.INACTIVE);
    }

    @Test
    @DisplayName("End-to-End: Security enforcement rejects unauthenticated and non-admin mutations")
    void securityEnforcement_RejectsUnauthorizedMutations() throws Exception {
        ProductCreateRequest request = new ProductCreateRequest(
                "Sneakers", null, "SHOES-001", new BigDecimal("89.99"), 30, "Footwear"
        );

        // 1. Unauthenticated POST -> 401
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());

        // 2. Non-admin POST -> 403
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        // 3. Unauthenticated DELETE -> 401
        mockMvc.perform(delete("/api/v1/products/1"))
                .andExpect(status().isUnauthorized());

        // 4. Non-admin DELETE -> 403
        mockMvc.perform(delete("/api/v1/products/1")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("End-to-End: POST /api/v1/products/batch retrieves multiple products with correct statuses (Public)")
    void getProductsBatch_EndToEnd_ReturnsAccurateStatuses() throws Exception {
        com.shopverse.productservice.entity.Product active = new com.shopverse.productservice.entity.Product(
                null, "Mechanical Keyboard", "RGB Gaming", "E2E-KEY-1", new BigDecimal("129.99"),
                25, "Electronics", ProductStatus.ACTIVE, "admin@shopverse.com", java.time.LocalDateTime.now(), java.time.LocalDateTime.now()
        );
        com.shopverse.productservice.entity.Product inactive = new com.shopverse.productservice.entity.Product(
                null, "Legacy Mouse", "Old model", "E2E-MOU-OLD", new BigDecimal("19.99"),
                0, "Electronics", ProductStatus.INACTIVE, "admin@shopverse.com", java.time.LocalDateTime.now(), java.time.LocalDateTime.now()
        );

        productRepository.save(active);
        productRepository.save(inactive);

        BatchProductRequest request = new BatchProductRequest(List.of(active.getId(), inactive.getId(), 999999L));

        mockMvc.perform(post("/api/v1/products/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isArray())
                .andExpect(jsonPath("$.products.length()").value(3))
                .andExpect(jsonPath("$.products[0].id").value(active.getId()))
                .andExpect(jsonPath("$.products[0].availabilityStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.products[0].name").value("Mechanical Keyboard"))
                .andExpect(jsonPath("$.products[1].id").value(inactive.getId()))
                .andExpect(jsonPath("$.products[1].availabilityStatus").value("INACTIVE"))
                .andExpect(jsonPath("$.products[2].id").value(999999))
                .andExpect(jsonPath("$.products[2].availabilityStatus").value("NOT_FOUND"));
    }
}

