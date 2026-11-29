package com.shopverse.apigateway.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ResourceLoader;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RsaPublicKeyConfigTest {

    private static final String TEST_PUBLIC_KEY_PEM = "-----BEGIN PUBLIC KEY-----\n" +
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAhL3pAUSJGJMPo0i1H/EO\n" +
            "RbF0fx/bmHN1Jk2iNDHkbCbwmLat4JUUoVBP4eUMOEjytFX5cuxwcBmbRipvZ6U4\n" +
            "zjTkMEVeBHhxKmo/hM2QSy6TX64nTJP5sqP5LojWxYvKIUNj1Lt8MXLJxoNAx+cT\n" +
            "eKpk1IZvW62G2eO8EtwLpGLWzhq9qIgwMD9H6x5FZtofXpvvCFf069n3Z/hJzGvo\nehOIkhCPis8QS1mWN3CMBL9K2G/lzh4e1w7Ykk//BKpM/TQ2oqNoluWDpt+CW02c\nhSsaFIbrZoSELm8QAbI970fpBLliBRDHtagfDuj/JR2E3dybRfgWjBYChJm5eRCt\ngQIDAQAB\n" +
            "-----END PUBLIC KEY-----";

    @Test
    @DisplayName("parsePublicKey: Successfully loads valid 2048-bit X.509 RSA public key")
    void parsePublicKey_Valid2048BitKey_ParsesSuccessfully() {
        RSAPublicKey publicKey = RsaPublicKeyConfig.parsePublicKey(TEST_PUBLIC_KEY_PEM, null);

        assertThat(publicKey).isNotNull();
        assertThat(publicKey.getAlgorithm()).isEqualTo("RSA");
        assertThat(publicKey.getModulus().bitLength()).isEqualTo(2048);
    }

    @Test
    @DisplayName("parsePublicKey: Rejects null or blank public key with clear error")
    void parsePublicKey_MissingOrBlank_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaPublicKeyConfig.parsePublicKey(null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key is not configured");

        assertThatThrownBy(() -> RsaPublicKeyConfig.parsePublicKey("   ", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key is not configured");
    }

    @Test
    @DisplayName("parsePublicKey: Rejects malformed key format without leaking secrets")
    void parsePublicKey_InvalidFormat_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaPublicKeyConfig.parsePublicKey("not-a-valid-base64-key", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to parse RSA public key: Invalid key format")
                .hasMessageNotContaining("not-a-valid-base64-key");
    }

    @Test
    @DisplayName("parsePublicKey: Rejects weak RSA key smaller than 2048 bits")
    void parsePublicKey_Sub2048BitKey_ThrowsIllegalStateException() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(1024);
        KeyPair weakPair = kpg.generateKeyPair();
        String weakPem = Base64.getEncoder().encodeToString(weakPair.getPublic().getEncoded());

        assertThatThrownBy(() -> RsaPublicKeyConfig.parsePublicKey(weakPem, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key must be at least 2048 bits");
    }

    @Test
    @DisplayName("parsePublicKey: Loads key from classpath resource when resource location is provided")
    void parsePublicKey_ClasspathResource_SuccessfullyLoaded() {
        ResourceLoader resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.getResource("classpath:test-public.pem"))
                .thenReturn(new ByteArrayResource(TEST_PUBLIC_KEY_PEM.getBytes()));

        RSAPublicKey key = RsaPublicKeyConfig.parsePublicKey("classpath:test-public.pem", resourceLoader);
        assertThat(key).isNotNull();
        assertThat(key.getModulus().bitLength()).isEqualTo(2048);
    }
}

