package com.barbellic.shared.crypto;

public class SecretEncryptionException extends RuntimeException {

    public SecretEncryptionException(String message, Throwable cause) {
        super(message, cause);
    }

    public SecretEncryptionException(String message) {
        super(message);
    }
}
