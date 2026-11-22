package com.barbellic.ingestion;

import com.barbellic.ingestion.internal.security.AesGcmTokenEncryptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmTokenEncryptorTest {

    private AesGcmTokenEncryptor encryptor;

    @BeforeEach
    void setUp() {
        byte[] keyBytes = new byte[32];
        new SecureRandom().nextBytes(keyBytes);
        String base64Key = Base64.getEncoder().encodeToString(keyBytes);
        encryptor = new AesGcmTokenEncryptor(base64Key);
    }

    @Test
    @DisplayName("Encrypt and decrypt: returns original plaintext")
    void encryptAndDecrypt_shouldReturnOriginalPlaintext() throws Exception {
        String originalToken = "hevy_access_token_1234567890abcdef";

        String encrypted = encryptor.encrypt(originalToken);

        assertThat(encrypted).isNotNull().isNotEqualTo(originalToken);
        String decrypted = encryptor.decrypt(encrypted);
        assertThat(decrypted).isEqualTo(originalToken);
    }

    @Test
    @DisplayName("Encrypt same plaintext twice: produces distinct ciphertexts due to random IV")
    void encrypt_shouldProduceDistinctCiphertextsForSameInput() throws Exception {
        String token = "my_secret_token";

        String ciphertext1 = encryptor.encrypt(token);
        String ciphertext2 = encryptor.encrypt(token);

        assertThat(ciphertext1).isNotEqualTo(ciphertext2);
        assertThat(encryptor.decrypt(ciphertext1)).isEqualTo(token);
        assertThat(encryptor.decrypt(ciphertext2)).isEqualTo(token);
    }

    @Test
    @DisplayName("Decrypt tampered ciphertext: throws authentication tag exception")
    void decrypt_tamperedCiphertext_shouldThrowException() throws Exception {
        String token = "sensitive_data";
        String encrypted = encryptor.encrypt(token);

        byte[] decoded = Base64.getDecoder().decode(encrypted);
        // Flip one bit in ciphertext
        decoded[decoded.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(decoded);

        assertThatThrownBy(() -> encryptor.decrypt(tampered))
            .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("Constructor: rejects Base64 keys that do not decode to 32 bytes")
    void constructor_invalidKeyLength_shouldThrow() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new AesGcmTokenEncryptor(shortKey))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("32 bytes");
    }
}
