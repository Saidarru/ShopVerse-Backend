package com.shopverse.aiservice.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;

/**
 * RSA Public Key Configuration for downstream RS256 JWT verification in AI Service.
 * Enforces asymmetric verification using an X.509 RSA public key (modulus >= 2048 bits).
 * Downstream services hold ONLY the public key; private key material is exclusive to User Service.
 */
@Configuration
public class RsaPublicKeyConfig {

    private static final Logger log = LoggerFactory.getLogger(RsaPublicKeyConfig.class);
    private static final int MIN_RSA_KEY_SIZE_BITS = 2048;

    private final String publicKeyPemOrPath;
    private final String issuer;
    private final String audience;
    private final ResourceLoader resourceLoader;

    public RsaPublicKeyConfig(
            @Value("${shopverse.jwt.rsa.public-key:}") String publicKeyPemOrPath,
            @Value("${shopverse.jwt.issuer:shopverse-user-service}") String issuer,
            @Value("${shopverse.jwt.audience:shopverse-services}") String audience,
            ResourceLoader resourceLoader) {
        this.publicKeyPemOrPath = publicKeyPemOrPath;
        this.issuer = issuer;
        this.audience = audience;
        this.resourceLoader = resourceLoader;
    }

    @Bean
    public RSAPublicKey rsaPublicKey() {
        return parsePublicKey(publicKeyPemOrPath, resourceLoader);
    }

    @Bean
    public JwtDecoder jwtDecoder(RSAPublicKey publicKey) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey)
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();

        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(issuer);
        OAuth2TokenValidator<Jwt> audienceValidator = token -> {
            List<String> tokenAudience = token.getAudience();
            if (tokenAudience != null && tokenAudience.contains(audience)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(
                    OAuth2ErrorCodes.INVALID_TOKEN,
                    "The token aud claim does not contain required audience: " + audience,
                    null
            ));
        };

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(withIssuer, audienceValidator));
        return decoder;
    }

    public static RSAPublicKey parsePublicKey(String keyPemOrPath, ResourceLoader resourceLoader) {
        if (keyPemOrPath == null || keyPemOrPath.trim().isEmpty()) {
            throw new IllegalStateException("RSA public key is not configured. Please configure shopverse.jwt.rsa.public-key or JWT_PUBLIC_KEY.");
        }
        String pem = resolveContent(keyPemOrPath, resourceLoader);
        try {
            String cleanPem = pem
                    .replace("\\n", "")
                    .replace("\r", "")
                    .replace("\n", "")
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replace("-----BEGIN RSA PUBLIC KEY-----", "")
                    .replace("-----END RSA PUBLIC KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] decoded = Base64.getDecoder().decode(cleanPem);
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            RSAPublicKey publicKey = (RSAPublicKey) keyFactory.generatePublic(new X509EncodedKeySpec(decoded));

            int bitLength = publicKey.getModulus().bitLength();
            if (bitLength < MIN_RSA_KEY_SIZE_BITS) {
                throw new IllegalArgumentException("RSA modulus length is " + bitLength + " bits, but minimum required is " + MIN_RSA_KEY_SIZE_BITS + " bits.");
            }
            log.info("Initialized RS256 verification with valid {} bit RSA public key", bitLength);
            return publicKey;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to parse RSA public key from configured value or file: " + e.getMessage(), e);
        }
    }

    private static String resolveContent(String valueOrPath, ResourceLoader resourceLoader) {
        String trimmed = valueOrPath.trim();
        if (trimmed.startsWith("-----BEGIN")) {
            return trimmed;
        }
        try {
            Resource resource = resourceLoader.getResource(trimmed);
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    return new String(is.readAllBytes(), StandardCharsets.UTF_8).trim();
                }
            }
        } catch (IOException e) {
            log.debug("Path [{}] could not be read as Resource: {}", trimmed, e.getMessage());
        }
        return trimmed;
    }
}
