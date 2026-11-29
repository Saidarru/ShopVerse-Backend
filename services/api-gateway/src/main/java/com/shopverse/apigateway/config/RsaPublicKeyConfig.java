package com.shopverse.apigateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA Public Key configuration for API Gateway edge JWT verification.
 * Loads X.509 RSA public key from PEM string or resource location.
 * Strictly enforces a minimum modulus length of 2048 bits.
 * Gateway holds ONLY the public key; private key material is never accessible to the Gateway.
 */
@Configuration
public class RsaPublicKeyConfig {

    private static final Logger log = LoggerFactory.getLogger(RsaPublicKeyConfig.class);
    private static final int MIN_RSA_KEY_SIZE_BITS = 2048;

    @Bean
    public RSAPublicKey rsaPublicKey(
            @Value("${shopverse.jwt.rsa.public-key:}") String publicKeyPemOrPath,
            ResourceLoader resourceLoader) {
        return parsePublicKey(publicKeyPemOrPath, resourceLoader);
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
            log.info("Successfully loaded RSA public key ({} bits) for API Gateway edge validation", bitLength);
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
                throw new IllegalStateException("Failed to read RSA public key resource from location: " + pemOrLocation);
            }
        }
        return pemOrLocation;
    }
}

