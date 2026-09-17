package iuh.fit.channelservice.service;

import iuh.fit.channelservice.policy.ChannelConfigPolicies;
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

    private final EntityManager entityManager;
    private final SecretCipher secretCipher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private final ChannelConfigPolicies configPolicies;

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
            ensureIdentityFingerprintIndex();
        } catch (Exception ex) {
            log.error("Không tạo được unique index cho dấu vân tay danh tính kênh. Chặn trùng bot vẫn "
                    + "hoạt động ở tầng ứng dụng, nhưng khe hở đua thì chưa đóng. Nếu lỗi nói về vi "
                    + "phạm ràng buộc duy nhất thì đang có hai kênh dùng chung một bot, cần xử lý "
                    + "bằng tay. Lỗi: {}", ex.getMessage());
        }
    }

    int backfillChannelVersions() {
        Integer updated = transactionTemplate.execute(status -> entityManager
                .createNativeQuery("UPDATE tenant_channels SET version = 0 WHERE version IS NULL")
                .executeUpdate());
        return updated != null ? updated : 0;
    }

    /**
     * Hibernate không sinh được index trên biểu thức JSONB nên phải tạo tay. Kèm
     * channel_type để danh tính của hai loại kênh khác nhau không bao giờ đụng nhau.
     */
    void ensureIdentityFingerprintIndex() {
        String key = ChannelConfigPolicies.IDENTITY_FINGERPRINT;
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "CREATE UNIQUE INDEX IF NOT EXISTS " + ChannelService.IDENTITY_FINGERPRINT_INDEX
                        + " ON tenant_channels (channel_type, (config ->> '" + key + "')) "
                        + "WHERE config ->> '" + key + "' IS NOT NULL")
                .executeUpdate());
    }

    int migratePlaintextSecrets() {
        if (configPolicies.secretKeys().isEmpty()) {
            return 0;
        }
        String pattern = SecretCipher.PREFIX + "%";
        StringBuilder where = new StringBuilder();
        for (String secretKey : configPolicies.secretKeys()) {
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
        for (String secretKey : configPolicies.secretKeys()) {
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
