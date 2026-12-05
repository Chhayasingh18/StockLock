package com.stocklock.health;

import com.stocklock.health.dto.HealthResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class HealthServiceTest {

    private HealthService healthService;

    @BeforeEach
    void setUp() {
        healthService = new HealthService();
    }

    @Test
    @DisplayName("Should return HealthResponse with valid application name, UP status, and dynamic timestamp")
    void shouldReturnValidHealthResponse() {
        Instant before = Instant.now().minusSeconds(1);

        HealthResponse response = healthService.getHealth();

        assertThat(response).isNotNull();
        assertThat(response.application()).isEqualTo("StockLock");
        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.timestamp()).isNotNull();
        assertThat(response.timestamp()).isAfterOrEqualTo(before);
        assertThat(response.timestamp()).isBeforeOrEqualTo(Instant.now().plusSeconds(1));
    }
}
