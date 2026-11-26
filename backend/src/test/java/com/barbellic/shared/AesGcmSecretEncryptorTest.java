package com.barbellic.shared;

import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import com.barbellic.shared.crypto.SecretEncryptionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmSecretEncryptorTest {

    private AesGcmSecretEncryptor encryptor;

    @BeforeEach
    void setUp() {
        byte[] keyBytes = new byte[32];
        new SecureRandom().nextBytes(keyBytes);
        encryptor = new AesGcmSecretEncryptor(Base64.getEncoder().encodeToString(keyBytes));
    }

    @Test
    @DisplayName("Encrypt and decrypt: returns original plaintext with unique IV per call")
    void encryptAndDecrypt_shouldRoundTripWithUniqueCiphertexts() {
        String original = "secret_value_1234567890abcdef";

        String ciphertext1 = encryptor.encrypt(original);
        String ciphertext2 = encryptor.encrypt(original);

        assertThat(ciphertext1).isNotEqualTo(original).isNotEqualTo(ciphertext2);
        assertThat(encryptor.decrypt(ciphertext1)).isEqualTo(original);
        assertThat(encryptor.decrypt(ciphertext2)).isEqualTo(original);
    }

    @Test
    @DisplayName("Decrypt tampered ciphertext: throws SecretEncryptionException")
    void decrypt_tamperedCiphertext_shouldThrowSecretEncryptionException() {
        String encrypted = encryptor.encrypt("sensitive_data");
        byte[] decoded = Base64.getDecoder().decode(encrypted);
        decoded[decoded.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(decoded);

        assertThatThrownBy(() -> encryptor.decrypt(tampered))
            .isInstanceOf(SecretEncryptionException.class);
    }

    @Test
    @DisplayName("Constructor: rejects blank, invalid Base64, and non-32-byte keys at startup")
    void constructor_invalidKeys_shouldFailFast() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new AesGcmSecretEncryptor(""))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("BARBELLIC_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new AesGcmSecretEncryptor("not-valid-base64!!!"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("BARBELLIC_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new AesGcmSecretEncryptor(shortKey))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("32 bytes");
    }
}
