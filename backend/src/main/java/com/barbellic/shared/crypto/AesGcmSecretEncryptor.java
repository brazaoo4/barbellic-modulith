package com.barbellic.shared.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

@Component
public class AesGcmSecretEncryptor {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int KEY_LENGTH_BYTES = 32;
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int MIN_CIPHERTEXT_BYTES = IV_LENGTH_BYTES + (TAG_LENGTH_BITS / 8);

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public AesGcmSecretEncryptor(@Value("${barbellic.encryption.secret-key}") String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalArgumentException(
                "BARBELLIC_ENCRYPTION_KEY must be set to a valid Base64-encoded 32-byte AES-256 key"
            );
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                "BARBELLIC_ENCRYPTION_KEY must be a valid Base64-encoded 32-byte AES-256 key",
                ex
            );
        }
        if (decoded.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("AES-256 secret key must be 32 bytes");
        }
        this.secretKey = new SecretKeySpec(decoded, "AES");
    }

    public String encrypt(String plainText) {
        if (plainText.isBlank()) {
            throw new IllegalArgumentException("Plaintext secret must not be blank");
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherText.length);
            buffer.put(iv);
            buffer.put(cipherText);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (GeneralSecurityException ex) {
            throw new SecretEncryptionException("Failed to encrypt secret", ex);
        }
    }

    public String decrypt(String base64Encrypted) {
        if (base64Encrypted.isBlank()) {
            throw new SecretEncryptionException("Encrypted secret must not be blank");
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(base64Encrypted);
            if (decoded.length < MIN_CIPHERTEXT_BYTES) {
                throw new SecretEncryptionException("Encrypted payload is shorter than AES-GCM IV + tag");
            }
            ByteBuffer buffer = ByteBuffer.wrap(decoded);
            byte[] iv = new byte[IV_LENGTH_BYTES];
            buffer.get(iv);
            byte[] cipherText = new byte[buffer.remaining()];
            buffer.get(cipherText);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw new SecretEncryptionException("Failed to decrypt secret", ex);
        }
    }
}
