package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.TelegramDeliveryStatus;
import iuh.fit.channelservice.model.TelegramInboundUpdate;
import iuh.fit.channelservice.model.TelegramOutboundDelivery;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TelegramInboundUpdateRepository;
import iuh.fit.channelservice.repository.TelegramOutboundDeliveryRepository;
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
class TelegramDeliveryTrackerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String MESSAGE_ID = "msg-1";

    @Mock
    private TelegramInboundUpdateRepository inboundRepository;
    @Mock
    private TelegramOutboundDeliveryRepository outboundRepository;

    @InjectMocks
    private TelegramDeliveryTracker tracker;

    @Test
    void updateLanDau_thiGianhDuoc() {
        when(inboundRepository.tryClaim(anyString(), anyString(), any())).thenReturn(1);

        assertThat(tracker.claimInboundUpdate(CHANNEL_ID, 42L)).isTrue();
        verify(inboundRepository).tryClaim(TelegramInboundUpdate.idOf(CHANNEL_ID, 42L), CHANNEL_ID, 42L);
    }

    @Test
    void updateDaXuLy_thiKhongGianhDuoc() {
        when(inboundRepository.tryClaim(anyString(), anyString(), any())).thenReturn(0);

        assertThat(tracker.claimInboundUpdate(CHANNEL_ID, 42L)).isFalse();
    }

    @Test
    void khoaChongTrungGomCaKenhLanUpdateId() {
        assertThat(TelegramInboundUpdate.idOf("kenh-a", 7L))
                .isNotEqualTo(TelegramInboundUpdate.idOf("kenh-b", 7L));
    }

    @Test
    void updateKhongCoUpdateId_thiVanChoDiTiep() {
        assertThat(tracker.claimInboundUpdate(CHANNEL_ID, null)).isTrue();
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

        TelegramOutboundDelivery saved = captureSaved();
        assertThat(saved.getStatus()).isEqualTo(TelegramDeliveryStatus.SENT);
        assertThat(saved.getChannel().getId()).isEqualTo(CHANNEL_ID);
        assertThat(saved.getChatId()).isEqualTo("555");
        assertThat(saved.getSentAt()).isNotNull();
    }

    @Test
    void ghiNhanGuiHong_luuLyDoDeNhinThayDuoc() {
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(delivery()));

        tracker.markFailed(MESSAGE_ID, channel(),"555", "Telegram từ chối: bot bị chặn");

        TelegramOutboundDelivery saved = captureSaved();
        assertThat(saved.getStatus()).isEqualTo(TelegramDeliveryStatus.FAILED);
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
        TelegramOutboundDelivery existing = delivery();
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
        TelegramOutboundDelivery existing = delivery();
        existing.setChannel(channel());
        existing.setChatId("555");
        when(outboundRepository.findById(MESSAGE_ID)).thenReturn(Optional.of(existing));

        tracker.markFailed(MESSAGE_ID, null, null, "conversation-service chết");

        TelegramOutboundDelivery saved = captureSaved();
        assertThat(saved.getChannel().getId()).isEqualTo(CHANNEL_ID);
        assertThat(saved.getChatId()).isEqualTo("555");
    }

    private TenantChannel channel() {
        return TenantChannel.builder().id(CHANNEL_ID).build();
    }

    private TelegramOutboundDelivery delivery() {
        return TelegramOutboundDelivery.builder()
                .messageId(MESSAGE_ID)
                .conversationId("conv-1")
                .status(TelegramDeliveryStatus.PENDING)
                .attempts(0)
                .createdAt(Instant.now())
                .build();
    }

    private TelegramOutboundDelivery captureSaved() {
        ArgumentCaptor<TelegramOutboundDelivery> captor =
                ArgumentCaptor.forClass(TelegramOutboundDelivery.class);
        verify(outboundRepository).save(captor.capture());
        return captor.getValue();
    }
}
