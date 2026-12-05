package com.stocklock.flashsale.exception;

public class InsufficientCampaignStockException extends RuntimeException {
    public InsufficientCampaignStockException(String message) {
        super(message);
    }
}
