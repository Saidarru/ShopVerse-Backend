package com.shopverse.userservice.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ResourceLoader;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RsaKeyConfigTest {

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
            "xGtSH+UDOVsjwKXwtV7B00VPwxrvCZBECiFv0p73VJMRT/motCWNDPgYn4rpHOqA\nV9/8o7oPExXFsFAtQLyJqwbNk96PTNrHXMGaK3Kr/c/6aj5ERA7gsFqbmQKBgF19\n" +
            "W67Cy5qxBX9KnYUfIH5faZXEWvaC41ywgn4d3tQmLLpqXgNz61qdG9eT2EnQgjTu\n9dMW3VlFiYg1MfdiD7n2Hyc8huzN8nfyTzHD3HBFw1fOlTL2KvqjDwXlNM3kGvLg\n" +
            "g+oKyCm8kTLZr34Vhlc5dw6t0ylzrw7xaL1GMIpZAoGAdimrTmEU4T6SAcVpgUXS\ngZapKQfkf9qOgwK6jn8MI9C/aGPQGdE+iF+RmKS0+astaMdGAY2Uv/vQCCSIJVNf\n" +
            "yeIfsP7LOE9sjIjklN/dtLcnGM/29c1nsiGjmgt7+d/aMBDReKEvWLtOReKttvRA\ngEBARXaW4N9wh3Fm5XcUa8I=\n" +
            "-----END PRIVATE KEY-----";

    private static final String TEST_PUBLIC_KEY_PEM = "-----BEGIN PUBLIC KEY-----\n" +
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAhL3pAUSJGJMPo0i1H/EO\n" +
            "RbF0fx/bmHN1Jk2iNDHkbCbwmLat4JUUoVBP4eUMOEjytFX5cuxwcBmbRipvZ6U4\n" +
            "zjTkMEVeBHhxKmo/hM2QSy6TX64nTJP5sqP5LojWxYvKIUNj1Lt8MXLJxoNAx+cT\n" +
            "eKpk1IZvW62G2eO8EtwLpGLWzhq9qIgwMD9H6x5FZtofXpvvCFf069n3Z/hJzGvo\n" +
            "ehOIkhCPis8QS1mWN3CMBL9K2G/lzh4e1w7Ykk//BKpM/TQ2oqNoluWDpt+CW02c\n" +
            "hSsaFIbrZoSELm8QAbI970fpBLliBRDHtagfDuj/JR2E3dybRfgWjBYChJm5eRCt\n" +
            "gQIDAQAB\n" +
            "-----END PUBLIC KEY-----";

    @Test
    @DisplayName("parsePrivateKey: Successfully loads valid 2048-bit PKCS#8 RSA private key")
    void parsePrivateKey_Valid2048BitKey_ParsesSuccessfully() {
        RSAPrivateKey privateKey = RsaKeyConfig.parsePrivateKey(TEST_PRIVATE_KEY_PEM, null);

        assertThat(privateKey).isNotNull();
        assertThat(privateKey.getAlgorithm()).isEqualTo("RSA");
        assertThat(privateKey.getModulus().bitLength()).isEqualTo(2048);
    }

    @Test
    @DisplayName("parsePublicKey: Successfully loads valid 2048-bit X.509 RSA public key")
    void parsePublicKey_Valid2048BitKey_ParsesSuccessfully() {
        RSAPublicKey publicKey = RsaKeyConfig.parsePublicKey(TEST_PUBLIC_KEY_PEM, null);

        assertThat(publicKey).isNotNull();
        assertThat(publicKey.getAlgorithm()).isEqualTo("RSA");
        assertThat(publicKey.getModulus().bitLength()).isEqualTo(2048);
    }

    @Test
    @DisplayName("parsePrivateKey: Rejects null or blank private key with clear error")
    void parsePrivateKey_MissingOrBlank_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaKeyConfig.parsePrivateKey(null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA private key is not configured");

        assertThatThrownBy(() -> RsaKeyConfig.parsePrivateKey("   ", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA private key is not configured");
    }

    @Test
    @DisplayName("parsePublicKey: Rejects null or blank public key with clear error")
    void parsePublicKey_MissingOrBlank_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaKeyConfig.parsePublicKey(null, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key is not configured");

        assertThatThrownBy(() -> RsaKeyConfig.parsePublicKey("   ", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key is not configured");
    }

    @Test
    @DisplayName("parsePrivateKey: Rejects malformed key format without leaking secrets")
    void parsePrivateKey_InvalidFormat_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaKeyConfig.parsePrivateKey("not-a-valid-base64-key", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to parse RSA private key: Invalid key format")
                .hasMessageNotContaining("not-a-valid-base64-key");
    }

    @Test
    @DisplayName("parsePublicKey: Rejects malformed key format without leaking secrets")
    void parsePublicKey_InvalidFormat_ThrowsIllegalStateException() {
        assertThatThrownBy(() -> RsaKeyConfig.parsePublicKey("not-a-valid-base64-key", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Failed to parse RSA public key: Invalid key format")
                .hasMessageNotContaining("not-a-valid-base64-key");
    }

    @Test
    @DisplayName("parsePrivateKey: Rejects weak RSA key smaller than 2048 bits")
    void parsePrivateKey_Sub2048BitKey_ThrowsIllegalStateException() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(1024);
        KeyPair weakPair = kpg.generateKeyPair();
        String weakPem = Base64.getEncoder().encodeToString(weakPair.getPrivate().getEncoded());

        assertThatThrownBy(() -> RsaKeyConfig.parsePrivateKey(weakPem, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA private key must be at least 2048 bits");
    }

    @Test
    @DisplayName("parsePublicKey: Rejects weak RSA key smaller than 2048 bits")
    void parsePublicKey_Sub2048BitKey_ThrowsIllegalStateException() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(1024);
        KeyPair weakPair = kpg.generateKeyPair();
        String weakPem = Base64.getEncoder().encodeToString(weakPair.getPublic().getEncoded());

        assertThatThrownBy(() -> RsaKeyConfig.parsePublicKey(weakPem, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RSA public key must be at least 2048 bits");
    }

    @Test
    @DisplayName("parseKey: Loads key from classpath resource when resource location is provided")
    void parseKey_ClasspathResource_SuccessfullyLoaded() {
        ResourceLoader resourceLoader = mock(ResourceLoader.class);
        when(resourceLoader.getResource("classpath:test-key.pem"))
                .thenReturn(new ByteArrayResource(TEST_PUBLIC_KEY_PEM.getBytes()));

        RSAPublicKey key = RsaKeyConfig.parsePublicKey("classpath:test-key.pem", resourceLoader);
        assertThat(key).isNotNull();
        assertThat(key.getModulus().bitLength()).isEqualTo(2048);
    }
}

