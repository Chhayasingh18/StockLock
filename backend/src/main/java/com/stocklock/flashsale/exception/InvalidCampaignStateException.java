package com.stocklock.flashsale.exception;

public class InvalidCampaignStateException extends RuntimeException {
    public InvalidCampaignStateException(String message) {
        super(message);
    }
}
