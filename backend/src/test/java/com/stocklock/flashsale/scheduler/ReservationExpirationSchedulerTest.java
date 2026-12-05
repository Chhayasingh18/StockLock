package com.stocklock.flashsale.scheduler;

import com.stocklock.flashsale.service.FlashSaleReservationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;

import java.lang.reflect.Method;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("ReservationExpirationScheduler Unit & Conditional Registration Tests")
class ReservationExpirationSchedulerTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(FlashSaleReservationService.class, () -> mock(FlashSaleReservationService.class))
            .withUserConfiguration(ReservationExpirationScheduler.class);

    @Test
    @DisplayName("expirePendingReservations — invokes service with current Instant")
    void schedulerInvokesServiceWithCurrentInstant() {
        FlashSaleReservationService service = mock(FlashSaleReservationService.class);
        when(service.expirePendingReservations(any(Instant.class))).thenReturn(3);
        ReservationExpirationScheduler scheduler = new ReservationExpirationScheduler(service);

        Instant before = Instant.now();
        scheduler.expirePendingReservations();
        Instant after = Instant.now();

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(service).expirePendingReservations(captor.capture());

        Instant captured = captor.getValue();
        assertThat(captured).isBetween(before, after);
    }

    @Test
    @DisplayName("expirePendingReservations — catches RuntimeException from sweep without propagating")
    void schedulerHandlesRuntimeExceptionSafely() {
        FlashSaleReservationService service = mock(FlashSaleReservationService.class);
        when(service.expirePendingReservations(any(Instant.class)))
                .thenThrow(new RuntimeException("Simulated DB timeout"));
        ReservationExpirationScheduler scheduler = new ReservationExpirationScheduler(service);

        assertThatNoException().isThrownBy(scheduler::expirePendingReservations);
        verify(service).expirePendingReservations(any(Instant.class));
    }

    @Test
    @DisplayName("Scheduler bean is absent when stocklock.expiration.scheduler.enabled=false")
    void schedulerAbsentWhenDisabled() {
        contextRunner
                .withPropertyValues("stocklock.expiration.scheduler.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(ReservationExpirationScheduler.class));
    }

    @Test
    @DisplayName("Scheduler bean is registered when enabled=true or property is omitted")
    void schedulerRegisteredWhenEnabledOrDefault() {
        contextRunner
                .withPropertyValues("stocklock.expiration.scheduler.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(ReservationExpirationScheduler.class));

        contextRunner
                .run(context -> assertThat(context).hasSingleBean(ReservationExpirationScheduler.class));
    }

    @Test
    @DisplayName("@Scheduled uses configurable fixed-delay property with 60000ms default")
    void scheduledAnnotationUsesConfigurableFixedDelay() throws NoSuchMethodException {
        Method method = ReservationExpirationScheduler.class.getMethod("expirePendingReservations");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);

        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString())
                .isEqualTo("${stocklock.expiration.scheduler.fixed-delay-ms:60000}");
    }
}
