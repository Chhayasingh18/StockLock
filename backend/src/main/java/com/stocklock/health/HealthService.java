package com.stocklock.health;

import com.stocklock.health.dto.HealthResponse;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class HealthService {

    private static final String APPLICATION_NAME = "StockLock";
    private static final String STATUS_UP = "UP";

    public HealthResponse getHealth() {
        return new HealthResponse(APPLICATION_NAME, STATUS_UP, Instant.now());
    }
}
