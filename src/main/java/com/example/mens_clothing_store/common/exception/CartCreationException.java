package com.example.mens_clothing_store.common.exception;

public class CartCreationException extends RuntimeException {
    public CartCreationException(String message) {
        super(message);
    }

    public CartCreationException(String message, Throwable cause) {
        super(message, cause);
    }
}
