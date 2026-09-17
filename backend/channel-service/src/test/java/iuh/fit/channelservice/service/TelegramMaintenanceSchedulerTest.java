package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TelegramWebhookCleanupTask;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TelegramInboundUpdateRepository;
import iuh.fit.channelservice.repository.TelegramOutboundDeliveryRepository;
import iuh.fit.channelservice.repository.TelegramWebhookCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.SecretCipher;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TelegramMaintenanceSchedulerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String EXPECTED_URL = "https://webhooks.example.com/api/v1/public/telegram/webhook/channel-1";

    @Mock
    private TelegramInboundUpdateRepository inboundUpdateRepository;
    @Mock
    private TelegramWebhookCleanupTaskRepository cleanupTaskRepository;
    @Mock
    private TelegramOutboundDeliveryRepository outboundDeliveryRepository;
    @Mock
    private TenantChannelRepository tenantChannelRepository;
    @Mock
    private TelegramApiClient telegramApiClient;
    @Mock
    private TelegramService telegramService;
    @Mock
    private SecretCipher secretCipher;

    @InjectMocks
    private TelegramMaintenanceScheduler scheduler;

    private TenantChannel telegramChannel() {
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId("tenant-1")
                .channelType(ChannelType.TELEGRAM)
                .isActive(true)
                .build();
        when(tenantChannelRepository.findByChannelType(ChannelType.TELEGRAM)).thenReturn(List.of(channel));
        when(telegramService.isConfigured(channel)).thenReturn(true);
        when(telegramService.expectedWebhookUrl(channel)).thenReturn(EXPECTED_URL);
        when(telegramService.botTokenOf(channel)).thenReturn("123456:AAEtoken");
        return channel;
    }

    private TelegramWebhookCleanupTask cleanupTask(int attempts) {
        return TelegramWebhookCleanupTask.builder()
                .id("task-1")
                .previousChannelId(CHANNEL_ID)
                .botToken("123456:AAEtoken")
                .botUsername("nexus_bot")
                .createdAt(Instant.now())
                .attempts(attempts)
                .resolved(false)
                .build();
    }

    @Test
    void raSoat_webhookTroSaiChoThiPhaiPhatHien() {
        telegramChannel();
        when(telegramApiClient.getWebhookInfo(anyString()))
                .thenReturn(TelegramWebhookInfo.builder().url("https://ke-khac.example.com/webhook/xyz").build());
        ListAppender<ILoggingEvent> logs = batLog();

        scheduler.raSoatWebhook();

        verify(telegramApiClient).getWebhookInfo("123456:AAEtoken");
        assertThat(logs.list)
                .anyMatch(e -> e.getLevel() == Level.ERROR
                        && e.getFormattedMessage().contains("Webhook lệch")
                        && e.getFormattedMessage().contains("ke-khac.example.com"));
        verify(telegramService, never()).reconnect(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void raSoat_webhookDungChoThiKhongCanhBaoGi() {
        telegramChannel();
        when(telegramApiClient.getWebhookInfo(anyString()))
                .thenReturn(TelegramWebhookInfo.builder().url(EXPECTED_URL).build());
        ListAppender<ILoggingEvent> logs = batLog();

        scheduler.raSoatWebhook();

        assertThat(logs.list).noneMatch(e -> e.getLevel() == Level.ERROR);
    }

    @Test
    void raSoat_webhookConDungSoKetNoiCu_thiCanhBao() {
        telegramChannel();
        when(telegramApiClient.getWebhookInfo(anyString()))
                .thenReturn(TelegramWebhookInfo.builder().url(EXPECTED_URL).maxConnections(40).build());
        when(telegramService.isMaxConnectionsOutdated(40)).thenReturn(true);
        ListAppender<ILoggingEvent> logs = batLog();

        scheduler.raSoatWebhook();

        assertThat(logs.list)
                .anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("Kết nối lại"));
        verify(telegramService, never()).reconnect(org.mockito.ArgumentMatchers.any());
    }

    private ListAppender<ILoggingEvent> batLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(TelegramMaintenanceScheduler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    @Test
    void raSoat_kenhTamDungThiKhongHoiTelegram() {
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .channelType(ChannelType.TELEGRAM)
                .isActive(false)
                .build();
        when(tenantChannelRepository.findByChannelType(ChannelType.TELEGRAM)).thenReturn(List.of(channel));

        scheduler.raSoatWebhook();

        verify(telegramApiClient, never()).getWebhookInfo(anyString());
    }

    @Test
    void goWebhookConNo_thanhCongThiDanhDauXong() {
        when(cleanupTaskRepository.findByResolvedFalseAndAttemptsLessThan(anyInt()))
                .thenReturn(List.of(cleanupTask(1)));

        scheduler.goNotWebhookConNo();

        verify(telegramApiClient).deleteWebhook("123456:AAEtoken");
        ArgumentCaptor<TelegramWebhookCleanupTask> captor =
                ArgumentCaptor.forClass(TelegramWebhookCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().isResolved()).isTrue();
        assertThat(captor.getValue().getResolvedAt()).isNotNull();
    }

    @Test
    void goWebhookConNo_hongThiTangSoLanThu() {
        when(cleanupTaskRepository.findByResolvedFalseAndAttemptsLessThan(anyInt()))
                .thenReturn(List.of(cleanupTask(1)));
        doThrow(new TelegramApiException("Unauthorized", 401))
                .when(telegramApiClient).deleteWebhook(anyString());

        scheduler.goNotWebhookConNo();

        ArgumentCaptor<TelegramWebhookCleanupTask> captor =
                ArgumentCaptor.forClass(TelegramWebhookCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().isResolved()).isFalse();
        assertThat(captor.getValue().getAttempts()).isEqualTo(2);
        assertThat(captor.getValue().getLastError()).contains("Unauthorized");
    }

    @Test
    void goWebhookConNo_tokenDangDuocKenhKhacDung_thiKhongGo() {
        when(cleanupTaskRepository.findByResolvedFalseAndAttemptsLessThan(anyInt()))
                .thenReturn(List.of(cleanupTask(1)));
        when(secretCipher.fingerprint("123456:AAEtoken")).thenReturn("van-tay");
        when(tenantChannelRepository.findFirstByBotTokenFingerprint("van-tay"))
                .thenReturn(java.util.Optional.of(TenantChannel.builder().id("kenh-moi").build()));

        scheduler.goNotWebhookConNo();

        verify(telegramApiClient, never()).deleteWebhook(anyString());
        ArgumentCaptor<TelegramWebhookCleanupTask> captor =
                ArgumentCaptor.forClass(TelegramWebhookCleanupTask.class);
        verify(cleanupTaskRepository).save(captor.capture());
        assertThat(captor.getValue().isResolved()).isTrue();
    }

    @Test
    void donDauVetCu_xoaTheoMocThoiGian() {
        when(inboundUpdateRepository.deleteProcessedBefore(org.mockito.ArgumentMatchers.any())).thenReturn(5);

        scheduler.donDauVetInboundCu();

        verify(inboundUpdateRepository).deleteProcessedBefore(org.mockito.ArgumentMatchers.any());
        verify(cleanupTaskRepository).deleteByResolvedTrueAndResolvedAtBefore(org.mockito.ArgumentMatchers.any());
        verify(outboundDeliveryRepository).deleteByStatusCreatedBefore(
                eq(List.of("SENT", "SKIPPED")), org.mockito.ArgumentMatchers.any());
        verify(outboundDeliveryRepository).deleteByStatusCreatedBefore(
                eq(List.of("FAILED")), org.mockito.ArgumentMatchers.any());
    }
}
