package com.shopverse.aiservice.mcp;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

/**
 * Utility helper generating cryptographically valid test RS256 JWTs
 * signed by the test RSA private key matching application-test.properties.
 */
public final class McpTestJwtHelper {

    private static final String TEST_PUBLIC_KEY = "-----BEGIN PUBLIC KEY-----\n" +
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAhL3pAUSJGJMPo0i1H/EO\n" +
            "RbF0fx/bmHN1Jk2iNDHkbCbwmLat4JUUoVBP4eUMOEjytFX5cuxwcBmbRipvZ6U4\n" +
            "zjTkMEVeBHhxKmo/hM2QSy6TX64nTJP5sqP5LojWxYvKIUNj1Lt8MXLJxoNAx+cT\n" +
            "eKpk1IZvW62G2eO8EtwLpGLWzhq9qIgwMD9H6x5FZtofXpvvCFf069n3Z/hJzGvo\n" +
            "ehOIkhCPis8QS1mWN3CMBL9K2G/lzh4e1w7Ykk//BKpM/TQ2oqNoluWDpt+CW02c\n" +
            "hSsaFIbrZoSELm8QAbI970fpBLliBRDHtagfDuj/JR2E3dybRfgWjBYChJm5eRCt\n" +
            "gQIDAQAB\n" +
            "-----END PUBLIC KEY-----";

    private static final String TEST_PRIVATE_KEY = "-----BEGIN PRIVATE KEY-----\n" +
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

    private static final NimbusJwtEncoder ENCODER;

    static {
        try {
            byte[] pubBytes = Base64.getDecoder().decode(
                    TEST_PUBLIC_KEY
                            .replace("-----BEGIN PUBLIC KEY-----", "")
                            .replace("-----END PUBLIC KEY-----", "")
                            .replaceAll("\\s+", ""));
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(pubBytes));

            byte[] privBytes = Base64.getDecoder().decode(
                    TEST_PRIVATE_KEY
                            .replace("-----BEGIN PRIVATE KEY-----", "")
                            .replace("-----END PRIVATE KEY-----", "")
                            .replaceAll("\\s+", ""));
            RSAPrivateKey privateKey = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(privBytes));

            RSAKey rsaKey = new RSAKey.Builder(publicKey).privateKey(privateKey).keyID("shopverse-key-1").build();
            ENCODER = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize test JWT RSA encoder", ex);
        }
    }

    private McpTestJwtHelper() {}

    public static String generateToken(String subject, String role) {
        String cleanRole = role.startsWith("ROLE_") ? role.substring(5) : role;
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("shopverse-user-service")
                .audience(List.of("shopverse-services"))
                .subject(subject)
                .claim("role", cleanRole)
                .claim("roles", List.of("ROLE_" + cleanRole))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId("shopverse-key-1").build();
        return ENCODER.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
