package com.stocklock.flashsale.exception;

public class InvalidReservationQuantityException extends RuntimeException {
    public InvalidReservationQuantityException(String message) {
        super(message);
    }
}
