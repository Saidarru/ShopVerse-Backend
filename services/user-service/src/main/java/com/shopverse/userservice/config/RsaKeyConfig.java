package com.shopverse.userservice.config;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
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
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;

/**
 * RSA Key Configuration for asymmetric JWT signing (RS256) and validation.
 * Loads PKCS#8 private keys and X.509 public keys from PEM strings or resource locations.
 * Enforces a minimum modulus length of 2048 bits for cryptographic security.
 */
@Configuration
public class RsaKeyConfig {

    private static final Logger log = LoggerFactory.getLogger(RsaKeyConfig.class);
    private static final int MIN_RSA_KEY_SIZE_BITS = 2048;

    private final String privateKeyPemOrPath;
    private final String publicKeyPemOrPath;
    private final String keyId;
    private final String issuer;
    private final String audience;
    private final ResourceLoader resourceLoader;

    public RsaKeyConfig(
            @Value("${shopverse.jwt.rsa.private-key:}") String privateKeyPemOrPath,
            @Value("${shopverse.jwt.rsa.public-key:}") String publicKeyPemOrPath,
            @Value("${shopverse.jwt.rsa.key-id:shopverse-key-1}") String keyId,
            @Value("${shopverse.jwt.issuer:shopverse-user-service}") String issuer,
            @Value("${shopverse.jwt.audience:shopverse-services}") String audience,
            ResourceLoader resourceLoader) {
        this.privateKeyPemOrPath = privateKeyPemOrPath;
        this.publicKeyPemOrPath = publicKeyPemOrPath;
        this.keyId = keyId;
        this.issuer = issuer;
        this.audience = audience;
        this.resourceLoader = resourceLoader;
    }

    @Bean
    public RSAPrivateKey rsaPrivateKey() {
        return parsePrivateKey(privateKeyPemOrPath, resourceLoader);
    }

    @Bean
    public RSAPublicKey rsaPublicKey() {
        return parsePublicKey(publicKeyPemOrPath, resourceLoader);
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAPrivateKey privateKey, RSAPublicKey publicKey) {
        RSAKey rsaKey = new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(keyId)
                .build();
        JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(rsaKey));
        return new NimbusJwtEncoder(jwkSource);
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

    public static RSAPrivateKey parsePrivateKey(String keyPemOrPath, ResourceLoader resourceLoader) {
        if (keyPemOrPath == null || keyPemOrPath.trim().isEmpty()) {
            throw new IllegalStateException("RSA private key is not configured. Please configure shopverse.jwt.rsa.private-key or JWT_PRIVATE_KEY.");
        }
        String pem = resolveContent(keyPemOrPath, resourceLoader);
        try {
            String cleanPem = pem
                    .replace("\\n", "")
                    .replace("\r", "")
                    .replace("\n", "")
                    .replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replace("-----BEGIN RSA PRIVATE KEY-----", "")
                    .replace("-----END RSA PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] decoded = Base64.getDecoder().decode(cleanPem);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            RSAPrivateKey privateKey = (RSAPrivateKey) kf.generatePrivate(spec);
            int bitLength = privateKey.getModulus().bitLength();
            if (bitLength < MIN_RSA_KEY_SIZE_BITS) {
                throw new IllegalStateException("RSA private key must be at least " + MIN_RSA_KEY_SIZE_BITS + " bits, but was " + bitLength);
            }
            log.info("Successfully loaded RSA private key ({} bits)", bitLength);
            return privateKey;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse RSA private key: Invalid key format", e);
        }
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
            X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            RSAPublicKey publicKey = (RSAPublicKey) kf.generatePublic(spec);
            int bitLength = publicKey.getModulus().bitLength();
            if (bitLength < MIN_RSA_KEY_SIZE_BITS) {
                throw new IllegalStateException("RSA public key must be at least " + MIN_RSA_KEY_SIZE_BITS + " bits, but was " + bitLength);
            }
            log.info("Successfully loaded RSA public key ({} bits)", bitLength);
            return publicKey;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse RSA public key: Invalid key format", e);
        }
    }

    private static String resolveContent(String pemOrLocation, ResourceLoader resourceLoader) {
        if (resourceLoader != null && (pemOrLocation.startsWith("classpath:") || pemOrLocation.startsWith("file:"))) {
            try {
                Resource resource = resourceLoader.getResource(pemOrLocation);
                try (InputStream in = resource.getInputStream()) {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Failed to read RSA key resource from location: " + pemOrLocation);
            }
        }
        return pemOrLocation;
    }
}
