package com.stocklock.flashsale.exception;

public class CustomerPurchaseLimitExceededException extends RuntimeException {
    public CustomerPurchaseLimitExceededException(String message) {
        super(message);
    }
}
