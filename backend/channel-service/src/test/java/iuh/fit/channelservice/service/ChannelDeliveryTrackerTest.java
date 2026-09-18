package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelDeliveryStatus;
import iuh.fit.channelservice.model.ChannelInboundEvent;
import iuh.fit.channelservice.model.ChannelOutboundDelivery;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelInboundEventRepository;
import iuh.fit.channelservice.repository.ChannelOutboundDeliveryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChannelDeliveryTrackerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String MESSAGE_ID = "msg-1";

    @Mock
    private ChannelInboundEventRepository inboundRepository;
    @Mock
    private ChannelOutboundDeliveryRepository outboundRepository;

    @InjectMocks
    private ChannelDeliveryTracker tracker;

    @Test
    void updateLanDau_thiGianhDuoc() {
        when(inboundRepository.tryClaim(anyString(), anyString(), any())).thenReturn(1);

        assertThat(tracker.claimInboundEvent(CHANNEL_ID, "42")).isTrue();
        verify(inboundRepository).tryClaim(ChannelInboundEvent.idOf(CHANNEL_ID, "42"), CHANNEL_ID, "42");
    }

    @Test
    void updateDaXuLy_thiKhongGianhDuoc() {
        when(inboundRepository.tryClaim(anyString(), anyString(), any())).thenReturn(0);

        assertThat(tracker.claimInboundEvent(CHANNEL_ID, "42")).isFalse();
    }

    @Test
    void khoaChongTrungGomCaKenhLanUpdateId() {
        assertThat(ChannelInboundEvent.idOf("kenh-a", "7"))
                .isNotEqualTo(ChannelInboundEvent.idOf("kenh-b", "7"));
    }

    @Test
    void updateKhongCoUpdateId_thiVanChoDiTiep() {
        assertThat(tracker.claimInboundEvent(CHANNEL_ID, null)).isTrue();
        verify(inboundRepository, never()).tryClaim(anyString(), anyString(), any());
    }

    @Test
    void tinNhanChuaAiNhan_thiGianhDuocQuyenGui() {
        when(outboundRepository.tryClaim(eq(MESSAGE_ID), eq("conv-1"), anyInt())).thenReturn(1);

        assertThat(tracker.claimOutbound(MESSAGE_ID, "conv-1")).isTrue();
    }

    @Test
    void tinNhanDaCoInstanceKhacNhan_thiKhongGianhDuoc() {
        when(outboundRepository.tryClaim(eq(MESSAGE_ID), eq("conv-1"), anyInt())).thenReturn(0);

        assertThat(tracker.claimOutbound(MESSAGE_ID, "conv-1")).isFalse();
    }

    @Test
    void ghiNhanDaGui_luuDayDuKenhVaDich() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(delivery()));

        tracker.markSent(MESSAGE_ID, channel(), "555");

        ChannelOutboundDelivery saved = captureSaved();
        assertThat(saved.getStatus()).isEqualTo(ChannelDeliveryStatus.SENT);
        assertThat(saved.getChannel().getId()).isEqualTo(CHANNEL_ID);
        assertThat(saved.getRecipientExternalId()).isEqualTo("555");
        assertThat(saved.getSentAt()).isNotNull();
    }

    @Test
    void ghiNhanGuiHong_luuLyDoDeNhinThayDuoc() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(delivery()));

        tracker.markFailed(MESSAGE_ID, channel(),"555", "Telegram từ chối: bot bị chặn");

        ChannelOutboundDelivery saved = captureSaved();
        assertThat(saved.getStatus()).isEqualTo(ChannelDeliveryStatus.FAILED);
        assertThat(saved.getLastError()).contains("bot bị chặn");
        assertThat(saved.getSentAt()).isNull();
    }

    @Test
    void lyDoLoiQuaDaiThiBiCatNgan() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(delivery()));

        tracker.markFailed(MESSAGE_ID, channel(),"555", "x".repeat(5000));

        assertThat(captureSaved().getLastError().length()).isLessThanOrEqualTo(503);
    }

    @Test
    void khongTimThayBanGhi_thiKhongNemLoi() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.empty());

        tracker.markSent(MESSAGE_ID, channel(), "555");

        verify(outboundRepository, never()).save(any());
    }

    @Test
    void loiKhiGhiTrangThai_thiNuotChuKhongNemRaNgoai() {
        when(outboundRepository.findById(MESSAGE_ID)).thenThrow(new RuntimeException("DB hỏng"));

        tracker.markFailed(MESSAGE_ID, channel(),"555", "lý do gốc");
    }

    @Test
    void tienDoGui_docTuBanGhi() {
        ChannelOutboundDelivery existing = delivery();
        existing.setSentParts(2);
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(existing));

        assertThat(tracker.sentParts(MESSAGE_ID)).isEqualTo(2);
    }

    @Test
    void tienDoGui_chuaCoBanGhiThiLa0() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.empty());

        assertThat(tracker.sentParts(MESSAGE_ID)).isZero();
    }

    @Test
    void ghiTienDoGui_xuongRepository() {
        tracker.markPartSent(MESSAGE_ID, 2);

        verify(outboundRepository).updateSentParts(MESSAGE_ID, 2);
    }

    @Test
    void daGianhQuyenGui_thiDuocCoiLaTinTelegram() {
        when(outboundRepository.existsById(MESSAGE_ID)).thenReturn(true);

        assertThat(tracker.isTracked(MESSAGE_ID)).isTrue();
    }

    @Test
    void khongTraDuocBanGhi_thiKhongCoiLaTinTelegram() {
        when(outboundRepository.existsById(MESSAGE_ID)).thenThrow(new RuntimeException("DB hỏng"));

        assertThat(tracker.isTracked(MESSAGE_ID)).isFalse();
    }

    @Test
    void ghiNhanGuiHongKhiChuaBietKenh_thiGiuNguyenKenhVaDichCu() {
        ChannelOutboundDelivery existing = delivery();
        existing.setChannel(channel());
        existing.setRecipientExternalId("555");
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(existing));

        tracker.markFailed(MESSAGE_ID, null, null, "conversation-service chết");

        ChannelOutboundDelivery saved = captureSaved();
        assertThat(saved.getChannel().getId()).isEqualTo(CHANNEL_ID);
        assertThat(saved.getRecipientExternalId()).isEqualTo("555");
    }

    private TenantChannel channel() {
        return TenantChannel.builder().id(CHANNEL_ID).build();
    }

    private ChannelOutboundDelivery delivery() {
        return ChannelOutboundDelivery.builder()
                .messageId(MESSAGE_ID)
                .conversationId("conv-1")
                .status(ChannelDeliveryStatus.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build();
    }

    private ChannelOutboundDelivery captureSaved() {
        ArgumentCaptor<ChannelOutboundDelivery> captor =
                ArgumentCaptor.forClass(ChannelOutboundDelivery.class);
        verify(outboundRepository).save(captor.capture());
        return captor.getValue();
    }
}
