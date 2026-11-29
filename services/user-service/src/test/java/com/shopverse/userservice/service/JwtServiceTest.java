package com.shopverse.userservice.service;

import com.nimbusds.jwt.SignedJWT;
import com.shopverse.userservice.config.RsaKeyConfig;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String TEST_PRIVATE_KEY_PEM = "-----BEGIN PRIVATE KEY-----\n" +
            "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQCEvekBRIkYkw+j\n" +
            "SLUf8Q5FsXR/H9uYc3UmTaI0MeRsJvCYtq3glRShUE/h5Qw4SPK0Vfly7HBwGZtG\n" +
            "Km9npTjONOQwRV4EeHEqaj+EzZBLLpNfridMk/myo/kuiNbFi8ohQ2PUu3wxcsnG\n" +
            "g0DH5xN4qmTUhm9brYbZ47wS3AukYtbOGr2oiDAwP0frHkVm2h9em+8IV/Tr2fdn\n" +
            "+EnMa+h6E4iSEI+KzxBLWZY3cIwEv0rYb+XOHh7XDtiST/8Eqkz9NDaio2iW5YOm\n" +
            "34JbTZyFKxoUhutmhIQubxABsj3vR+kEuWIFEMe1qB8O6P8lHYTd3JtF+BaMFgKE\n" +
            "mbl5EK2BAgMBAAECggEAC1YxUMyGxWik5qH6ZxeWK5VV4NgKkAT3Ub3CX0EOFD8I\n" +
            "oBBE/hfZXtQOOHmQfzuar9RiZSJkkWxcbqQH5vMNTI4nmWhJOOpE5vWTRm8sdkFM\ncJjd7hw6sHsw2DyzVASF7yyTWXsoJox6R1gVF6WIbA8oZJ61IsApktEQck9k9qVj\n" +
            "W6gUTX1pC2XvLbPMEXT6l6qQ1HKKp5a84BG8/Z6SPN9CT/gi8sIA9lDiqNFYVZQZ\n3tB7o/ZKCrRh+9KDpw4pVlbAYyrPjmJVVNJKOZuUqC5z9zTVc0voLnsB5qdmAOdH\n" +
            "s6feBFhSy8HA5PBIid/0yLZi32drdt4yMWOgDT53uQKBgQC1sy0feKZPBHNnRPdF\nvc8qBzKwo2INMvY6liihy6Dtm5jis1kyK1J4r9wiyT+TyfTcWEJosR3UO27Kc1S6\n" +
            "yh/e53S2PSLJxPVnZibrphf76iIQkCXgTaj9QQNQRFDp0TDITtwQ+nH8N5MIUaAU\n88V8EUAWzzk8XJFugD34Qs1SqQKBgQC7BaynriBAvMqztg2UN2ZCl3Qytqdy4/w2\n" +
            "8r+ju64nkCujkSLLiv83Be88dK4c1yvPR6tveXmE6wp2D+k36Rz3oT0MDgUW8P+5\nxbcYKW6sUdO0t7wPX5Mbp5Z8Iz9TqGTje15URgA9DMySBcEAGAoqDelTDE5a1qjC\n" +
            "e5IfW5KjGQKBgQC0vZnqD1KnkU7Wb/Tki+3R6b0TlkJHzOS/3HRolSzsjnWjNDJK\nxGtSH+UDOVsjwKXwtV7B00VPwxrvCZBECiFv0p73VJMRT/motCWNDPgYn4rpHOqA\nV9/8o7oPExXFsFAtQLyJqwbNk96PTNrHXMGaK3Kr/c/6aj5ERA7gsFqbmQKBgF19\n" +
            "W67Cy5qxBX9KnYUfIH5faZXEWvaC41ywgn4d3tQmLLpqXgNz61qdG9eT2EnQgjTu\n9dMW3VlFiYg1MfdiD7n2Hyc8huzN8nfyTzHD3HBFw1fOlTL2KvqjDwXlNM3kGvLg\n" +
            "g+oKyCm8kTLZr34Vhlc5dw6t0ylzrw7xaL1GMIpZAoGAdimrTmEU4T6SAcVpgUXS\ngZapKQfkf9qOgwK6jn8MI9C/aGPQGdE+iF+RmKS0+astaMdGAY2Uv/vQCCSIJVNf\n" +
            "yeIfsP7LOE9sjIjklN/dtLcnGM/29c1nsiGjmgt7+d/aMBDReKEvWLtOReKttvRA\ngEBARXaW4N9wh3Fm5XcUa8I=\n" +
            "-----END PRIVATE KEY-----";

    private static final String TEST_PUBLIC_KEY_PEM = "-----BEGIN PUBLIC KEY-----\n" +
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAhL3pAUSJGJMPo0i1H/EO\n" +
            "RbF0fx/bmHN1Jk2iNDHkbCbwmLat4JUUoVBP4eUMOEjytFX5cuxwcBmbRipvZ6U4\n" +
            "zjTkMEVeBHhxKmo/hM2QSy6TX64nTJP5sqP5LojWxYvKIUNj1Lt8MXLJxoNAx+cT\n" +
            "eKpk1IZvW62G2eO8EtwLpGLWzhq9qIgwMD9H6x5FZtofXpvvCFf069n3Z/hJzGvo\nehOIkhCPis8QS1mWN3CMBL9K2G/lzh4e1w7Ykk//BKpM/TQ2oqNoluWDpt+CW02c\nhSsaFIbrZoSELm8QAbI970fpBLliBRDHtagfDuj/JR2E3dybRfgWjBYChJm5eRCt\ngQIDAQAB\n" +
            "-----END PUBLIC KEY-----";

    private JwtService jwtService;
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        RsaKeyConfig config = new RsaKeyConfig(
                TEST_PRIVATE_KEY_PEM,
                TEST_PUBLIC_KEY_PEM,
                "shopverse-key-1",
                "shopverse-user-service",
                "shopverse-services",
                null
        );
        RSAPrivateKey privateKey = config.rsaPrivateKey();
        RSAPublicKey publicKey = config.rsaPublicKey();
        JwtEncoder jwtEncoder = config.jwtEncoder(privateKey, publicKey);
        jwtDecoder = config.jwtDecoder(publicKey);

        jwtService = new JwtService(
                jwtEncoder,
                900,
                "shopverse-key-1",
                "shopverse-user-service",
                "shopverse-services"
        );
    }

    @Test
    @DisplayName("generateAccessToken: Generates valid RS256 token with kid, audience, and all required claims")
    void generateAccessToken_GeneratesValidRs256Token() throws Exception {
        User user = new User(
                42L,
                "Clara Oswald",
                "clara@example.com",
                "+1-555-0199",
                "hash",
                Role.USER,
                UserStatus.ACTIVE,
                "SYSTEM",
                LocalDateTime.now(),
                LocalDateTime.now()
        );

        String token = jwtService.generateAccessToken(user);
        assertThat(token).isNotBlank();

        // 1. Inspect raw JWS header using Nimbus SignedJWT
        SignedJWT signedJWT = SignedJWT.parse(token);
        assertThat(signedJWT.getHeader().getAlgorithm().getName()).isEqualTo("RS256");
        assertThat(signedJWT.getHeader().getKeyID()).isEqualTo("shopverse-key-1");

        // 2. Decode and validate using RS256 JwtDecoder
        Jwt decoded = jwtDecoder.decode(token);
        assertThat(decoded.getSubject()).isEqualTo("42");
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("shopverse-user-service");
        assertThat(decoded.getAudience()).contains("shopverse-services");
        assertThat(decoded.getClaimAsString("email")).isEqualTo("clara@example.com");
        assertThat(decoded.getClaimAsString("name")).isEqualTo("Clara Oswald");
        assertThat(decoded.getClaimAsString("role")).isEqualTo("USER");
        assertThat(decoded.getClaimAsStringList("roles")).containsExactly("ROLE_USER");

        Instant iat = decoded.getIssuedAt();
        Instant exp = decoded.getExpiresAt();
        assertThat(iat).isNotNull();
        assertThat(exp).isNotNull();
        assertThat(exp.getEpochSecond() - iat.getEpochSecond()).isEqualTo(900L);
    }
}

