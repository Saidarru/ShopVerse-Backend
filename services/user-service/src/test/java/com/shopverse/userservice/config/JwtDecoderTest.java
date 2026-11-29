package com.shopverse.userservice.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtDecoderTest {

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

    private RSAPrivateKey privateKey;
    private RSAPublicKey publicKey;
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
        privateKey = config.rsaPrivateKey();
        publicKey = config.rsaPublicKey();
        jwtDecoder = config.jwtDecoder(publicKey);
    }

    private String createSignedJwt(RSAPrivateKey signingKey, String issuer, List<String> audience, Date exp) throws Exception {
        return createSignedJwt(signingKey, issuer, audience, new Date(), exp);
    }

    private String createSignedJwt(RSAPrivateKey signingKey, String issuer, List<String> audience, Date issueTime, Date exp) throws Exception {
        JWSSigner signer = new RSASSASigner(signingKey);
        JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                .subject("123")
                .issuer(issuer)
                .audience(audience)
                .issueTime(issueTime)
                .expirationTime(exp)
                .claim("email", "test@shopverse.com")
                .claim("role", "USER")
                .build();

        SignedJWT signedJWT = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("shopverse-key-1").build(),
                claimsSet
        );
        signedJWT.sign(signer);
        return signedJWT.serialize();
    }

    @Test
    @DisplayName("decode: Successfully validates and decodes genuine RS256 token")
    void decode_ValidRs256Token_DecodesSuccessfully() throws Exception {
        Date exp = new Date(System.currentTimeMillis() + 900_000);
        String token = createSignedJwt(privateKey, "shopverse-user-service", List.of("shopverse-services"), exp);

        Jwt decoded = jwtDecoder.decode(token);
        assertThat(decoded.getSubject()).isEqualTo("123");
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("shopverse-user-service");
        assertThat(decoded.getAudience()).contains("shopverse-services");
    }

    @Test
    @DisplayName("decode: Rejects token with wrong issuer")
    void decode_WrongIssuer_ThrowsJwtValidationException() throws Exception {
        Date exp = new Date(System.currentTimeMillis() + 900_000);
        String token = createSignedJwt(privateKey, "untrusted-issuer", List.of("shopverse-services"), exp);

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtValidationException.class)
                .hasMessageContaining("iss");
    }

    @Test
    @DisplayName("decode: Rejects token with wrong audience")
    void decode_WrongAudience_ThrowsJwtValidationException() throws Exception {
        Date exp = new Date(System.currentTimeMillis() + 900_000);
        String token = createSignedJwt(privateKey, "shopverse-user-service", List.of("other-audience"), exp);

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtValidationException.class)
                .hasMessageContaining("aud");
    }

    @Test
    @DisplayName("decode: Rejects expired token")
    void decode_ExpiredToken_ThrowsJwtValidationException() throws Exception {
        Date iat = new Date(System.currentTimeMillis() - 300_000);
        Date exp = new Date(System.currentTimeMillis() - 120_000);
        String token = createSignedJwt(privateKey, "shopverse-user-service", List.of("shopverse-services"), iat, exp);

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    @DisplayName("decode: Rejects token signed by untrusted RSA key")
    void decode_UntrustedRsaKey_ThrowsBadJwtException() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair untrustedPair = kpg.generateKeyPair();

        Date exp = new Date(System.currentTimeMillis() + 900_000);
        String token = createSignedJwt((RSAPrivateKey) untrustedPair.getPrivate(), "shopverse-user-service", List.of("shopverse-services"), exp);

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(BadJwtException.class);
    }

    @Test
    @DisplayName("decode: Rejects token signed with HS256 algorithm")
    void decode_Hs256Token_ThrowsBadJwtException() throws Exception {
        JWSSigner signer = new MACSigner("ShopVerseSuperSecretKeyForJwtTokenSigningMustBe256BitsLong!".getBytes(StandardCharsets.UTF_8));
        JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                .subject("123")
                .issuer("shopverse-user-service")
                .audience(List.of("shopverse-services"))
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + 900_000))
                .build();

        SignedJWT hs256Jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).build(),
                claimsSet
        );
        hs256Jwt.sign(signer);
        String token = hs256Jwt.serialize();

        assertThatThrownBy(() -> jwtDecoder.decode(token))
                .isInstanceOf(BadJwtException.class);
    }
}

