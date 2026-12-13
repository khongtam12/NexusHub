package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelDeliveryStatus;
import iuh.fit.channelservice.model.ChannelInboundEvent;
import iuh.fit.channelservice.model.ChannelOutboundDelivery;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.util.SecretCipher;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chạy trên Postgres thật (giống contextLoads): các native query, unique index biểu
 * thức trên JSONB và hành vi ON DELETE đều không kiểm tra được bằng mock.
 */
@SpringBootTest
@TestPropertySource(properties = "channel.secret.encryption-key=dGVzdC1vbmx5LWtleS0zMi1ieXRlcy0hIS0xMjM0NTY=")
class ChannelPersistenceIntegrationTest {

    @Autowired
    private TenantChannelRepository channelRepository;
    @Autowired
    private ChannelInboundEventRepository inboundRepository;
    @Autowired
    private ChannelOutboundDeliveryRepository outboundRepository;
    @Autowired
    private ChannelConversationBindingRepository bindingRepository;
    @Autowired
    private ChannelCleanupTaskRepository cleanupTaskRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private SecretCipher secretCipher;

    private final String run = UUID.randomUUID().toString().substring(0, 8);
    private final List<String> channelIds = new ArrayList<>();
    private final List<String> messageIds = new ArrayList<>();
    private final List<String> taskIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        messageIds.forEach(id -> outboundRepository.deleteById(id));
        taskIds.forEach(id -> cleanupTaskRepository.deleteById(id));
        channelIds.forEach(id -> channelRepository.findById(id).ifPresent(channelRepository::delete));
    }

    private TenantChannel telegram(String fingerprint) {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, "token-" + run);
        if (fingerprint != null) {
            config.put(ChannelConfigPolicies.IDENTITY_FINGERPRINT, fingerprint);
        }
        TenantChannel saved = channelRepository.saveAndFlush(TenantChannel.builder()
                .tenantId("tenant-" + run)
                .channelType(ChannelType.TELEGRAM)
                .displayName("Bot " + run)
                .config(config)
                .isActive(true)
                .build());
        channelIds.add(saved.getId());
        return saved;
    }

    private Object scalar(String sql, Object... params) {
        var query = entityManager.createNativeQuery(sql);
        for (int i = 0; i < params.length; i++) {
            query.setParameter(i + 1, params[i]);
        }
        List<?> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Test
    void outboundMediaCheckpointsAreIndependentAndSurviveReclaim() {
        String messageId = "out-media-" + run;
        messageIds.add(messageId);
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);

        ChannelOutboundDelivery initial = outboundRepository.findById(messageId).orElseThrow();
        assertThat(initial.getSentTextParts()).isZero();
        assertThat(initial.getSentAttachmentParts()).isZero();
        assertThat(outboundRepository.updateSentTextParts(messageId, 2)).isEqualTo(1);
        assertThat(outboundRepository.updateSentTextParts(messageId, 1)).isEqualTo(1);
        assertThat(outboundRepository.updateSentAttachmentParts(messageId, 1)).isEqualTo(1);

        ChannelOutboundDelivery delivery = outboundRepository.findById(messageId).orElseThrow();
        delivery.setStatus(ChannelDeliveryStatus.FAILED);
        outboundRepository.saveAndFlush(delivery);
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);

        ChannelOutboundDelivery reclaimed = outboundRepository.findById(messageId).orElseThrow();
        assertThat(reclaimed.getSentTextParts()).isEqualTo(2);
        assertThat(reclaimed.getSentAttachmentParts()).isEqualTo(1);
        assertThat(reclaimed.getSentParts()).isZero();
    }

    @Test
    void legacyOutboundDeliveryKeepsUnknownMediaCheckpoints() {
        String messageId = "out-legacy-" + run;
        messageIds.add(messageId);
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);
        ChannelOutboundDelivery delivery = outboundRepository.findById(messageId).orElseThrow();
        delivery.setSentTextParts(null);
        delivery.setSentAttachmentParts(null);
        outboundRepository.saveAndFlush(delivery);

        assertThat(outboundRepository.updateSentTextParts(messageId, 1)).isZero();
        assertThat(outboundRepository.updateSentAttachmentParts(messageId, 1)).isZero();
        ChannelOutboundDelivery legacy = outboundRepository.findById(messageId).orElseThrow();
        assertThat(legacy.getSentTextParts()).isNull();
        assertThat(legacy.getSentAttachmentParts()).isNull();
    }

    // ------------------------------------------------------------ danh tính kênh

    @Test
    void uniqueIndexChanHaiKenhTelegramCungDauVanTay() {
        telegram("fp-" + run);

        assertThatThrownBy(() -> telegram("fp-" + run))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(((DataIntegrityViolationException) ex).getMostSpecificCause().getMessage())
                        .contains("ux_tenant_channels_identity_fingerprint"));
    }

    @Test
    void khongCoDauVanTayThiKhongBiUniqueIndexChan() {
        telegram(null);
        telegram(null);
    }

    // ------------------------------------------------- chan doan kenh cho khu vuc quan tri

    @Test
    void chanDoanKenhTraDungTruongVaKhongMangTheoConfig() {
        TenantChannel channel = telegram("fp-chan-doan-" + run);
        channelRepository.recordInboundError(channel.getId(), "Webhook bi tu choi", 1758362130L);

        List<TenantChannelRepository.ChannelDiagnosticsView> views =
                channelRepository.findDiagnosticsByTenantId("tenant-" + run);

        assertThat(views).hasSize(1);
        TenantChannelRepository.ChannelDiagnosticsView view = views.get(0);
        assertThat(view.getId()).isEqualTo(channel.getId());
        assertThat(view.getChannelType()).isEqualTo("TELEGRAM");
        assertThat(view.getDisplayName()).isEqualTo("Bot " + run);
        assertThat(view.getActive()).isTrue();
        assertThat(view.getDeletedAt()).isNull();
        assertThat(view.getLastInboundError()).isEqualTo("Webhook bi tu choi");
        // TelegramService ghi mốc này bằng getEpochSecond(), không phải millis.
        assertThat(view.getLastInboundErrorAt()).isEqualTo(1758362130L);
    }

    @Test
    void chanDoanKenhKhongCoLoiInboundThiHaiTruongDoLaNull() {
        telegram("fp-khong-loi-" + run);

        List<TenantChannelRepository.ChannelDiagnosticsView> views =
                channelRepository.findDiagnosticsByTenantId("tenant-" + run);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getLastInboundError()).isNull();
        assertThat(views.get(0).getLastInboundErrorAt()).isNull();
    }

    @Test
    void chanDoanKenhVanLietKeKenhDaXoaMemKemMocXoa() {
        TenantChannel channel = telegram("fp-xoa-mem-" + run);
        channel.setDeletedAt(java.time.LocalDateTime.now());
        channelRepository.saveAndFlush(channel);

        List<TenantChannelRepository.ChannelDiagnosticsView> views =
                channelRepository.findDiagnosticsByTenantId("tenant-" + run);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).getDeletedAt()).isNotNull();
    }

    @Test
    void chanDoanKenhKhongTraKenhCuaTenantKhac() {
        telegram("fp-tenant-khac-" + run);

        assertThat(channelRepository.findDiagnosticsByTenantId("tenant-khong-ton-tai-" + run)).isEmpty();
    }

    @Test
    void dauVanTayLuuDangThoVaTraCuuDuocTheoLoaiKenh() {
        TenantChannel channel = telegram("fp-tra-cuu-" + run);

        Object raw = scalar("SELECT config ->> 'identityFingerprint' FROM tenant_channels WHERE id = ?1", channel.getId());
        assertThat(raw).isEqualTo("fp-tra-cuu-" + run);
        assertThat(channelRepository.findFirstByIdentityFingerprint("TELEGRAM", "fp-tra-cuu-" + run))
                .get().extracting(TenantChannel::getId).isEqualTo(channel.getId());
        assertThat(channelRepository.findFirstByIdentityFingerprint("FB_MESSENGER", "fp-tra-cuu-" + run)).isEmpty();
        // Đọc qua native query vẫn đi qua converter nên token đã được giải mã.
        assertThat(channelRepository.findFirstByIdentityFingerprint("TELEGRAM", "fp-tra-cuu-" + run).get()
                .getConfig().get(TelegramService.CONFIG_BOT_TOKEN)).isEqualTo("token-" + run);
    }

    @Test
    void botTokenDuocMaHoaConDauVanTayThiKhong() {
        TenantChannel channel = telegram("fp-ma-hoa-" + run);

        Object storedToken = scalar("SELECT config ->> 'botToken' FROM tenant_channels WHERE id = ?1", channel.getId());
        assertThat(secretCipher.isEncrypted(String.valueOf(storedToken))).isTrue();
    }

    @Test
    void ghiVaXoaLoiInboundKhongLamMatDauVanTay() {
        TenantChannel channel = telegram("fp-loi-" + run);

        channelRepository.recordInboundError(channel.getId(), "hỏng", 123L);
        Map<String, Object> afterRecord = channelRepository.findById(channel.getId()).orElseThrow().getConfig();
        assertThat(afterRecord).containsEntry(ChannelConfigPolicies.IDENTITY_FINGERPRINT, "fp-loi-" + run)
                .containsEntry(TelegramService.CONFIG_LAST_INBOUND_ERROR, "hỏng")
                .containsEntry(TelegramService.CONFIG_BOT_TOKEN, "token-" + run);

        channelRepository.clearInboundError(channel.getId());
        Map<String, Object> afterClear = channelRepository.findById(channel.getId()).orElseThrow().getConfig();
        assertThat(afterClear).containsEntry(ChannelConfigPolicies.IDENTITY_FINGERPRINT, "fp-loi-" + run)
                .doesNotContainKey(TelegramService.CONFIG_LAST_INBOUND_ERROR);
    }

    // ------------------------------------------------------------ inbound

    @Test
    void chongTrungSuKienDen() {
        TenantChannel channel = telegram(null);
        String id = ChannelInboundEvent.idOf(channel.getId(), "42");

        assertThat(inboundRepository.tryClaim(id, channel.getId(), "42")).isEqualTo(1);
        assertThat(inboundRepository.tryClaim(id, channel.getId(), "42")).isZero();

        inboundRepository.release(id);
        assertThat(inboundRepository.tryClaim(id, channel.getId(), "42")).isEqualTo(1);
    }

    // ------------------------------------------------------------ outbound

    @Test
    void chiemQuyenGuiTin() {
        String messageId = "msg-" + run;
        messageIds.add(messageId);

        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);
        // Đang PENDING, chưa quá hạn: instance khác không chiếm được.
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isZero();

        ChannelOutboundDelivery delivery = outboundRepository.findById(messageId).orElseThrow();
        delivery.setStatus(ChannelDeliveryStatus.FAILED);
        outboundRepository.saveAndFlush(delivery);
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);
        assertThat(outboundRepository.findById(messageId).orElseThrow().getAttempts()).isEqualTo(2);

        ChannelOutboundDelivery sent = outboundRepository.findById(messageId).orElseThrow();
        sent.setStatus(ChannelDeliveryStatus.SENT);
        outboundRepository.saveAndFlush(sent);
        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isZero();

        assertThat(outboundRepository.updateSentParts(messageId, 2)).isEqualTo(1);
        assertThat(outboundRepository.findById(messageId).orElseThrow().getSentParts()).isEqualTo(2);
    }

    @Test
    void chiemLaiTinPendingQuaHan() {
        String messageId = "msg-cu-" + run;
        messageIds.add(messageId);
        outboundRepository.tryClaim(messageId, "conv-1", 5);
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "UPDATE channel_outbound_deliveries SET claimed_at = now() - interval '10 minutes' WHERE message_id = ?1")
                .setParameter(1, messageId).executeUpdate());

        assertThat(outboundRepository.tryClaim(messageId, "conv-1", 5)).isEqualTo(1);
    }

    @Test
    void donBanGhiGuiTheoTrangThaiVaMocThoiGian() {
        String sentId = "msg-sent-" + run;
        String failedId = "msg-failed-" + run;
        messageIds.add(sentId);
        messageIds.add(failedId);
        outboundRepository.tryClaim(sentId, "conv-1", 5);
        outboundRepository.tryClaim(failedId, "conv-1", 5);
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "UPDATE channel_outbound_deliveries SET created_at = now() - interval '40 days', "
                        + "status = CASE WHEN message_id = ?1 THEN 'SENT' ELSE 'FAILED' END "
                        + "WHERE message_id IN (?1, ?2)")
                .setParameter(1, sentId).setParameter(2, failedId).executeUpdate());

        int deleted = outboundRepository.deleteByStatusCreatedBefore(List.of("SENT", "SKIPPED"),
                Instant.now().minusSeconds(30L * 24 * 3600));

        assertThat(deleted).isEqualTo(1);
        assertThat(outboundRepository.existsById(sentId)).isFalse();
        assertThat(outboundRepository.existsById(failedId)).isTrue();
    }

    // ------------------------------------------------------------ binding

    @Test
    void upsertBindingVaDocKemKenh() {
        TenantChannel channel = telegram(null);
        String conversationId = "conv-" + run;

        bindingRepository.upsert(conversationId, channel.getId(), "555", "555");
        bindingRepository.upsert(conversationId, channel.getId(), "777", "666");

        var binding = bindingRepository.findWithChannel(conversationId).orElseThrow();
        assertThat(binding.getExternalChatId()).isEqualTo("777");
        assertThat(binding.getExternalUserId()).isEqualTo("666");
        assertThat(binding.getChannel().getId()).isEqualTo(channel.getId());
        assertThat(binding.getMetadata()).isNull();
    }

    // ------------------------------------------------------------ xoá cứng kênh

    @Test
    void xoaCungKenh_thiXoaChongTrungVaBindingNhungGiuBanGhiGui() {
        TenantChannel channel = telegram(null);
        String conversationId = "conv-xoa-" + run;
        String messageId = "msg-xoa-" + run;
        messageIds.add(messageId);
        inboundRepository.tryClaim(ChannelInboundEvent.idOf(channel.getId(), "1"), channel.getId(), "1");
        bindingRepository.upsert(conversationId, channel.getId(), "555", "555");
        outboundRepository.tryClaim(messageId, conversationId, 5);
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "UPDATE channel_outbound_deliveries SET channel_id = ?1 WHERE message_id = ?2")
                .setParameter(1, channel.getId()).setParameter(2, messageId).executeUpdate());

        channelRepository.deleteById(channel.getId());
        channelRepository.flush();

        assertThat(inboundRepository.existsById(ChannelInboundEvent.idOf(channel.getId(), "1"))).isFalse();
        assertThat(bindingRepository.existsById(conversationId)).isFalse();
        assertThat(outboundRepository.existsById(messageId)).isTrue();
        assertThat(scalar("SELECT channel_id FROM channel_outbound_deliveries WHERE message_id = ?1", messageId))
                .isNull();
    }

    // ------------------------------------------------------------ cleanup task

    @Test
    void cleanupTaskMaHoaCredentialVaLocTheoLoaiKenh() {
        ChannelCleanupTask task = cleanupTaskRepository.saveAndFlush(ChannelCleanupTask.builder()
                .channelType(ChannelType.TELEGRAM)
                .previousChannelId("kenh-cu-" + run)
                .credential("token-cu-" + run)
                .label("bot_cu")
                .createdAt(Instant.now())
                .attempts(1)
                .resolved(false)
                .build());
        taskIds.add(task.getId());

        Object stored = scalar("SELECT credential FROM channel_cleanup_tasks WHERE id = ?1", task.getId());
        assertThat(secretCipher.isEncrypted(String.valueOf(stored))).isTrue();
        assertThat(cleanupTaskRepository.findByChannelTypeAndResolvedFalseAndAttemptsLessThan(ChannelType.TELEGRAM, 10))
                .extracting(ChannelCleanupTask::getId).contains(task.getId());
        assertThat(cleanupTaskRepository.findByChannelTypeAndResolvedFalseAndAttemptsLessThan(ChannelType.FB_MESSENGER, 10))
                .extracting(ChannelCleanupTask::getId).doesNotContain(task.getId());
    }
}
