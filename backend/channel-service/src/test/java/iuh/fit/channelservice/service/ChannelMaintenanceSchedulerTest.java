package iuh.fit.channelservice.service;

import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.ChannelInboundEventRepository;
import iuh.fit.channelservice.repository.ChannelOutboundDeliveryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChannelMaintenanceSchedulerTest {

    @Mock
    private ChannelInboundEventRepository inboundEventRepository;
    @Mock
    private ChannelCleanupTaskRepository cleanupTaskRepository;
    @Mock
    private ChannelOutboundDeliveryRepository outboundDeliveryRepository;

    @InjectMocks
    private ChannelMaintenanceScheduler scheduler;

    @Test
    void donDauVetCu_xoaTheoMocThoiGian() {
        ReflectionTestUtils.setField(scheduler, "inboundRetentionDays", 7);
        ReflectionTestUtils.setField(scheduler, "deliveryRetentionDays", 30);
        ReflectionTestUtils.setField(scheduler, "failedDeliveryRetentionDays", 90);
        when(inboundEventRepository.deleteProcessedBefore(any())).thenReturn(5);

        scheduler.donDuLieuCu();

        ArgumentCaptor<Instant> inboundThreshold = ArgumentCaptor.forClass(Instant.class);
        verify(inboundEventRepository).deleteProcessedBefore(inboundThreshold.capture());
        assertThat(inboundThreshold.getValue())
                .isCloseTo(Instant.now().minus(Duration.ofDays(7)), within(Duration.ofMinutes(1)));
        verify(cleanupTaskRepository).deleteByResolvedTrueAndResolvedAtBefore(any());

        ArgumentCaptor<Instant> sentThreshold = ArgumentCaptor.forClass(Instant.class);
        verify(outboundDeliveryRepository).deleteByStatusCreatedBefore(eq(List.of("SENT", "SKIPPED")),
                sentThreshold.capture());
        assertThat(sentThreshold.getValue())
                .isCloseTo(Instant.now().minus(Duration.ofDays(30)), within(Duration.ofMinutes(1)));

        ArgumentCaptor<Instant> failedThreshold = ArgumentCaptor.forClass(Instant.class);
        verify(outboundDeliveryRepository).deleteByStatusCreatedBefore(eq(List.of("FAILED")),
                failedThreshold.capture());
        assertThat(failedThreshold.getValue())
                .isCloseTo(Instant.now().minus(Duration.ofDays(90)), within(Duration.ofMinutes(1)));
    }

    @Test
    void loiKhiDon_thiNuotLoiDeLanChaySauVanChay() {
        when(inboundEventRepository.deleteProcessedBefore(any())).thenThrow(new IllegalStateException("db chết"));

        scheduler.donDuLieuCu();
    }
}
