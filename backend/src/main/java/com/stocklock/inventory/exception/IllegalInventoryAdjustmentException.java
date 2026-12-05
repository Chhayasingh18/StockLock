package com.stocklock.inventory.exception;

public class IllegalInventoryAdjustmentException extends RuntimeException {
    public IllegalInventoryAdjustmentException(String message) {
        super(message);
    }
}
