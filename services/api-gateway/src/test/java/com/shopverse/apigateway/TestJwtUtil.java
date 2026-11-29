package com.shopverse.apigateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Date;
import java.util.List;

/**
 * Utility for generating test JWTs in API Gateway test suites.
 * Uses test-only 2048-bit RSA keys for RS256 signing matching application-test.properties.
 */
public class TestJwtUtil {

    public static final String DEFAULT_ISSUER = "shopverse-user-service";
    public static final String DEFAULT_AUDIENCE = "shopverse-services";
    public static final String DEFAULT_KEY_ID = "shopverse-key-1";

    public static final String TEST_PRIVATE_KEY_PEM = "-----BEGIN PRIVATE KEY-----\n" +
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
            "g+oKyCm8kTLZr34Vhlc5dw6t0ylzrw7xaL1GMIpZAoGAdimrTmEU4T6SAcVpgUXS\ngZapKQfkf9qOgwK6jn8MI9C/aGPQGdE+iF+RmKS0+astaMdGAY2Uv/vQCCSIJVNf\nyeIfsP7LOE9sjIjklN/dtLcnGM/29c1nsiGjmgt7+d/aMBDReKEvWLtOReKttvRA\ngEBARXaW4N9wh3Fm5XcUa8I=\n" +
            "-----END PRIVATE KEY-----";

    private static final RSAPrivateKey TEST_PRIVATE_KEY;

    static {
        try {
            String clean = TEST_PRIVATE_KEY_PEM
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] bytes = Base64.getDecoder().decode(clean);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            TEST_PRIVATE_KEY = (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(bytes));
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static String generateValidToken(Long userId, String email, String role) {
        return generateRs256Token(TEST_PRIVATE_KEY, DEFAULT_ISSUER, List.of(DEFAULT_AUDIENCE), userId, email, role, 900);
    }

    public static String generateExpiredToken(Long userId, String email, String role) {
        return generateRs256Token(TEST_PRIVATE_KEY, DEFAULT_ISSUER, List.of(DEFAULT_AUDIENCE), userId, email, role, -300);
    }

    public static String generateTokenWithInvalidSecret(Long userId, String email, String role) {
        return generateTokenWithUntrustedRsaKey(userId, email, role);
    }

    public static String generateTokenWithUntrustedRsaKey(Long userId, String email, String role) {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair untrustedPair = kpg.generateKeyPair();
            return generateRs256Token((RSAPrivateKey) untrustedPair.getPrivate(), DEFAULT_ISSUER, List.of(DEFAULT_AUDIENCE), userId, email, role, 900);
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate untrusted RSA key token", e);
        }
    }

    public static String generateTokenWithInvalidIssuer(Long userId, String email, String role) {
        return generateRs256Token(TEST_PRIVATE_KEY, "foreign-untrusted-issuer", List.of(DEFAULT_AUDIENCE), userId, email, role, 900);
    }

    public static String generateTokenWithInvalidAudience(Long userId, String email, String role) {
        return generateRs256Token(TEST_PRIVATE_KEY, DEFAULT_ISSUER, List.of("foreign-audience"), userId, email, role, 900);
    }

    public static String generateTokenWithHs256(Long userId, String email, String role) {
        try {
            JWSSigner signer = new MACSigner("ShopVerseSuperSecretKeyForJwtTokenSigningMustBe256BitsLong!".getBytes(StandardCharsets.UTF_8));
            long nowMillis = System.currentTimeMillis();

            JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                    .subject(userId != null ? userId.toString() : "1")
                    .issuer(DEFAULT_ISSUER)
                    .audience(List.of(DEFAULT_AUDIENCE))
                    .claim("email", email)
                    .claim("name", "Test User")
                    .claim("role", role)
                    .claim("roles", List.of("ROLE_" + role))
                    .issueTime(new Date(nowMillis))
                    .expirationTime(new Date(nowMillis + 900_000))
                    .build();

            SignedJWT signedJWT = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsSet);
            signedJWT.sign(signer);
            return signedJWT.serialize();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate HS256 JWT", e);
        }
    }

    public static String generateRs256Token(RSAPrivateKey privateKey, String issuer, List<String> audience,
                                            Long userId, String email, String role, long ttlSeconds) {
        try {
            JWSSigner signer = new RSASSASigner(privateKey);
            long nowMillis = System.currentTimeMillis();
            Date iat = ttlSeconds < 0 ? new Date(nowMillis - 600_000) : new Date(nowMillis);
            Date exp = new Date(nowMillis + (ttlSeconds * 1000));

            JWTClaimsSet claimsSet = new JWTClaimsSet.Builder()
                    .subject(userId != null ? userId.toString() : "1")
                    .issuer(issuer)
                    .audience(audience)
                    .claim("email", email)
                    .claim("name", "Test User")
                    .claim("role", role)
                    .claim("roles", List.of("ROLE_" + role))
                    .issueTime(iat)
                    .expirationTime(exp)
                    .build();

            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .keyID(DEFAULT_KEY_ID)
                    .build();

            SignedJWT signedJWT = new SignedJWT(header, claimsSet);
            signedJWT.sign(signer);
            return signedJWT.serialize();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate RS256 test JWT", e);
        }
    }
}
