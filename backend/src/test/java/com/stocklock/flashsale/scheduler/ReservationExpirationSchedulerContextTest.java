package com.stocklock.flashsale.scheduler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@DisplayName("ReservationExpirationScheduler Test Profile Context Tests")
class ReservationExpirationSchedulerContextTest {

    @Autowired(required = false)
    private ReservationExpirationScheduler scheduler;

    @Test
    @DisplayName("Test profile disables ReservationExpirationScheduler by default")
    void schedulerDisabledInTestProfile() {
        assertThat(scheduler).isNull();
    }
}
