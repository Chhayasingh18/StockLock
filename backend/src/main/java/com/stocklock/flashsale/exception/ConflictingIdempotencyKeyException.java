package com.stocklock.flashsale.exception;

public class ConflictingIdempotencyKeyException extends RuntimeException {
    public ConflictingIdempotencyKeyException(String message) {
        super(message);
    }
}
