package iuh.fit.contactservice.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class ContactChannelUniquenessRunner implements ApplicationRunner {

    static final String UNIQUE_INDEX = "ux_contact_channels_tenant_channel_user";

    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (indexExists()) {
                return;
            }
            int filled = backfillTenantIds();
            if (filled > 0) {
                log.info("Đã điền tenant_id cho {} định danh kênh có từ trước", filled);
            }
            int removed = removeSameContactDuplicates();
            if (removed > 0) {
                log.info("Đã xoá {} định danh kênh lặp y hệt trên cùng một contact", removed);
            }
            createUniqueIndexIfNoDuplicates();
        } catch (Exception ex) {
            log.error("Không bảo đảm được tính duy nhất của định danh kênh ({}): {}", UNIQUE_INDEX, ex.getMessage(), ex);
        }
    }

    boolean indexExists() {
        Number count = (Number) entityManager
                .createNativeQuery("SELECT count(*) FROM pg_indexes WHERE indexname = :name")
                .setParameter("name", UNIQUE_INDEX)
                .getSingleResult();
        return count.longValue() > 0;
    }

    int backfillTenantIds() {
        Integer updated = transactionTemplate.execute(status -> entityManager.createNativeQuery(
                "UPDATE contact_channels cc SET tenant_id = c.tenant_id FROM contacts c "
                        + "WHERE c.id = cc.contact_id AND cc.tenant_id IS NULL")
                .executeUpdate());
        return updated != null ? updated : 0;
    }

    int removeSameContactDuplicates() {
        Integer deleted = transactionTemplate.execute(status -> entityManager.createNativeQuery(
                "DELETE FROM contact_channels a USING contact_channels b "
                        + "WHERE a.contact_id = b.contact_id AND a.channel_type = b.channel_type "
                        + "AND a.external_user_id = b.external_user_id AND a.id > b.id")
                .executeUpdate());
        return deleted != null ? deleted : 0;
    }

    boolean createUniqueIndexIfNoDuplicates() {
        @SuppressWarnings("unchecked")
        List<Object[]> duplicates = entityManager.createNativeQuery(
                "SELECT tenant_id, channel_type, external_user_id, count(*) FROM contact_channels "
                        + "WHERE tenant_id IS NOT NULL "
                        + "GROUP BY tenant_id, channel_type, external_user_id HAVING count(*) > 1")
                .setMaxResults(20)
                .getResultList();
        if (!duplicates.isEmpty()) {
            log.error("Chưa tạo được unique index {}: còn định danh kênh thuộc nhiều contact khác nhau. "
                    + "Gộp các contact trùng bằng chức năng merge rồi khởi động lại service. Trong lúc đó "
                    + "tin nhắn của những khách này có thể lỗi. Các bộ trùng (tenant/kênh/định danh/số dòng): {}",
                    UNIQUE_INDEX, describe(duplicates));
            return false;
        }
        transactionTemplate.executeWithoutResult(status -> entityManager.createNativeQuery(
                "CREATE UNIQUE INDEX IF NOT EXISTS " + UNIQUE_INDEX
                        + " ON contact_channels (tenant_id, channel_type, external_user_id)"
                        + " WHERE tenant_id IS NOT NULL")
                .executeUpdate());
        log.info("Đã tạo unique index {}", UNIQUE_INDEX);
        return true;
    }

    private String describe(List<Object[]> rows) {
        return rows.stream()
                .map(row -> row[0] + "/" + row[1] + "/" + row[2] + " x" + row[3])
                .collect(Collectors.joining(", "));
    }
}
