package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.TelegramConversationBinding;
import iuh.fit.channelservice.model.TelegramInboundUpdate;
import iuh.fit.channelservice.model.TelegramOutboundDelivery;
import iuh.fit.channelservice.util.SecretCipher;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChannelSecretMigrationRunner implements ApplicationRunner {

    private static final List<String> SECRET_KEYS = List.of(
            TelegramService.CONFIG_BOT_TOKEN,
            TelegramService.CONFIG_WEBHOOK_SECRET);

    static final List<ChannelForeignKey> CHANNEL_FOREIGN_KEYS = List.of(
            new ChannelForeignKey("telegram_inbound_updates", TelegramInboundUpdate.CHANNEL_FK, "CASCADE",
                    "DELETE FROM telegram_inbound_updates t"
                            + " WHERE NOT EXISTS (SELECT 1 FROM tenant_channels c WHERE c.id = t.channel_id)"),
            new ChannelForeignKey("telegram_outbound_deliveries", TelegramOutboundDelivery.CHANNEL_FK, "SET NULL",
                    "UPDATE telegram_outbound_deliveries t SET channel_id = NULL WHERE t.channel_id IS NOT NULL"
                            + " AND NOT EXISTS (SELECT 1 FROM tenant_channels c WHERE c.id = t.channel_id)"),
            new ChannelForeignKey("telegram_conversation_bindings", TelegramConversationBinding.CHANNEL_FK, "CASCADE",
                    "DELETE FROM telegram_conversation_bindings t"
                            + " WHERE NOT EXISTS (SELECT 1 FROM tenant_channels c WHERE c.id = t.channel_id)"));

    record ChannelForeignKey(String table, String name, String onDelete, String orphanCleanupSql) {
    }

    private final EntityManager entityManager;
    private final SecretCipher secretCipher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            int backfilled = backfillChannelVersions();
            if (backfilled > 0) {
                log.info("Đã gán version = 0 cho {} kênh có từ trước khi có khoá lạc quan", backfilled);
            }
        } catch (Exception ex) {
            log.error("Không gán được version cho kênh cũ, sửa những kênh này sẽ lỗi: {}", ex.getMessage(), ex);
        }

        try {
            int migrated = migratePlaintextSecrets();
            if (migrated > 0) {
                log.info("Đã mã hoá secret cho {} kênh còn lưu plaintext từ trước", migrated);
            }
        } catch (Exception ex) {
            log.error("Không chuyển đổi được secret plaintext sang dạng mã hoá: {}", ex.getMessage(), ex);
        }

        try {
            int filled = backfillBotTokenFingerprints();
            if (filled > 0) {
                log.info("Đã điền dấu vân tay bot token cho {} kênh", filled);
            }
        } catch (Exception ex) {
            log.error("Không điền được dấu vân tay bot token: {}", ex.getMessage(), ex);
        }

        try {
            ensureBotTokenFingerprintIndex();
        } catch (Exception ex) {
            log.error("Không tạo được unique index cho dấu vân tay bot token. Chặn trùng token vẫn "
                    + "hoạt động ở tầng ứng dụng, nhưng khe hở đua thì chưa đóng. Nếu lỗi nói về vi "
                    + "phạm ràng buộc duy nhất thì đang có hai kênh dùng chung một bot, cần xử lý "
                    + "bằng tay. Lỗi: {}", ex.getMessage());
        }

        for (ChannelForeignKey fk : CHANNEL_FOREIGN_KEYS) {
            try {
                ensureChannelForeignKey(fk);
            } catch (Exception ex) {
                log.error("Không tạo được khoá ngoại {} trên {}: {}", fk.name(), fk.table(), ex.getMessage(), ex);
            }
        }
    }

    int backfillChannelVersions() {
        Integer updated = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("UPDATE tenant_channels SET version = 0 WHERE version IS NULL")
                .executeUpdate());
        return updated != null ? updated : 0;
    }

    boolean ensureChannelForeignKey(ChannelForeignKey fk) {
        Number existing = (Number) entityManager
                .createNativeQuery("SELECT count(*) FROM pg_constraint WHERE conname = :name")
                .setParameter("name", fk.name())
                .getSingleResult();
        if (existing.longValue() > 0) {
            return false;
        }
        transactionTemplate.executeWithoutResult(status -> {
            int cleaned = entityManager.createNativeQuery(fk.orphanCleanupSql()).executeUpdate();
            if (cleaned > 0) {
                log.warn("Đã dọn {} hàng của {} trỏ tới kênh không còn tồn tại trước khi tạo {}",
                        cleaned, fk.table(), fk.name());
            }
            entityManager.createNativeQuery("ALTER TABLE " + fk.table() + " ADD CONSTRAINT " + fk.name()
                    + " FOREIGN KEY (channel_id) REFERENCES tenant_channels (id) ON DELETE " + fk.onDelete())
                    .executeUpdate();
        });
        log.info("Đã tạo khoá ngoại {} trên {}", fk.name(), fk.table());
        return true;
    }

    void ensureBotTokenFingerprintIndex() {
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "CREATE UNIQUE INDEX IF NOT EXISTS " + ChannelService.BOT_TOKEN_FINGERPRINT_INDEX
                        + " ON tenant_channels (bot_token_fingerprint) "
                        + "WHERE bot_token_fingerprint IS NOT NULL")
                .executeUpdate());
    }

    int backfillBotTokenFingerprints() {
        Query select = entityManager.createNativeQuery(
                "SELECT id, config::text FROM tenant_channels "
                        + "WHERE channel_type = 'TELEGRAM' AND bot_token_fingerprint IS NULL "
                        + "AND config ->> '" + TelegramService.CONFIG_BOT_TOKEN + "' IS NOT NULL");

        @SuppressWarnings("unchecked")
        List<Object[]> rows = select.getResultList();
        int filled = 0;
        for (Object[] row : rows) {
            String id = String.valueOf(row[0]);
            try {
                Boolean done = transactionTemplate.execute(status -> fillFingerprint(id, String.valueOf(row[1])));
                filled += Boolean.TRUE.equals(done) ? 1 : 0;
            } catch (Exception ex) {
                log.error("Không điền được dấu vân tay cho kênh {}: {}", id, ex.getMessage());
            }
        }
        return filled;
    }

    private boolean fillFingerprint(String id, String rawConfig) {
        if (rawConfig == null || rawConfig.isBlank()) {
            return false;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> config = objectMapper.readValue(rawConfig, Map.class);
        if (!(config.get(TelegramService.CONFIG_BOT_TOKEN) instanceof String stored) || stored.isBlank()) {
            return false;
        }
        String fingerprint = secretCipher.fingerprint(secretCipher.decrypt(stored));
        if (fingerprint == null) {
            return false;
        }
        Query update = entityManager.createNativeQuery(
                "UPDATE tenant_channels SET bot_token_fingerprint = :fingerprint WHERE id = :id");
        update.setParameter("fingerprint", fingerprint);
        update.setParameter("id", id);
        update.executeUpdate();
        return true;
    }

    int migratePlaintextSecrets() {
        String pattern = SecretCipher.PREFIX + "%";
        StringBuilder where = new StringBuilder();
        for (String secretKey : SECRET_KEYS) {
            if (where.length() > 0) {
                where.append(" OR ");
            }
            where.append("(config ->> '").append(secretKey).append("' IS NOT NULL AND config ->> '")
                    .append(secretKey).append("' NOT LIKE :pattern)");
        }

        Query select = entityManager
                .createNativeQuery("SELECT id, config::text FROM tenant_channels WHERE " + where);
        select.setParameter("pattern", pattern);

        @SuppressWarnings("unchecked")
        List<Object[]> rows = select.getResultList();
        int migrated = 0;
        for (Object[] row : rows) {
            String id = String.valueOf(row[0]);
            try {
                Boolean done = transactionTemplate.execute(status -> migrateOne(id, String.valueOf(row[1])));
                migrated += Boolean.TRUE.equals(done) ? 1 : 0;
            } catch (Exception ex) {
                log.error("Không mã hoá được secret của kênh {}: {}", id, ex.getMessage());
            }
        }
        return migrated;
    }

    private boolean migrateOne(String id, String rawConfig) {
        if (rawConfig == null || rawConfig.isBlank()) {
            return false;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> config = objectMapper.readValue(rawConfig, Map.class);
        Map<String, Object> updated = new LinkedHashMap<>(config);

        boolean changed = false;
        for (String secretKey : SECRET_KEYS) {
            if (updated.get(secretKey) instanceof String value
                    && !value.isEmpty()
                    && !secretCipher.isEncrypted(value)) {
                updated.put(secretKey, secretCipher.encrypt(value));
                changed = true;
            }
        }
        if (!changed) {
            return false;
        }

        Query update = entityManager.createNativeQuery(
                "UPDATE tenant_channels SET config = CAST(:config AS jsonb) WHERE id = :id");
        update.setParameter("config", objectMapper.writeValueAsString(updated));
        update.setParameter("id", id);
        update.executeUpdate();
        return true;
    }
}
