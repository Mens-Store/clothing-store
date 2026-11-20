package com.example.mens_clothing_store.common.exception;

public class ProductImageLimitExceededException extends RuntimeException {
    public ProductImageLimitExceededException(String message) {
        super(message);
    }
}
