package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface KnowledgeSourceRepository extends JpaRepository<KnowledgeSource, String> {
    List<KnowledgeSource> findByTenantId(String tenantId);

    Optional<KnowledgeSource> findByIdAndTenantId(String id, String tenantId);

    // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D2) -- filter
    // "Source" ở trang Content: lấy id các nguồn thuộc 1 loại connector, rồi
    // KnowledgeContentService lọc content theo sourceId IN (...). Không JOIN
    // thẳng trong Specification của KnowledgeContent vì entity đó không có
    // quan hệ JPA sang KnowledgeSource (chỉ sourceId dạng chuỗi).
    List<KnowledgeSource> findByTenantIdAndConnectorKind(String tenantId, ConnectorKind connectorKind);

    /**
     * Giai đoạn H2 -- nguồn tới hạn sync tự động. Không lọc theo tenant: đây
     * là job nền chạy cho toàn hệ thống, không có ngữ cảnh người dùng.
     */
    @Query("""
            SELECT s FROM KnowledgeSource s
             WHERE s.autoSyncEnabled = true
               AND s.nextSyncAt IS NOT NULL
               AND s.nextSyncAt <= :now
             ORDER BY s.nextSyncAt ASC
            """)
    List<KnowledgeSource> findDueForAutoSync(@Param("now") LocalDateTime now, Pageable pageable);

    /**
     * Giai đoạn H2 -- claim + dời lịch trong MỘT câu UPDATE nguyên tử.
     *
     * <p>Vì sao không phải "đọc rồi ghi": {@code findDueForAutoSync} ở 2
     * instance chạy song song đều thấy cùng một nguồn tới hạn. Nếu mỗi bên tự
     * tạo run thì cùng 1 nguồn bị crawl 2 lần một lúc -- vừa phí, vừa đập vào
     * site nguồn gấp đôi nhịp đã cam kết. Điều kiện {@code nextSyncAt <= :now}
     * nằm ngay trong UPDATE nên chỉ một bên đổi được dòng; bên thua nhận 0 và
     * bỏ qua IM LẶNG (đúng hành vi, không phải sự cố) -- cùng khuôn
     * {@code SourceSyncRunRepository.claimRun}.
     *
     * <p>{@code @Transactional} đặt thẳng ở đây có chủ đích: {@code @Modifying}
     * bắt buộc có transaction, mà bean gọi nó ({@code SourceSyncScheduler})
     * KHÔNG được tự bọc {@code @Transactional} -- một transaction ôm cả vòng
     * lặp sẽ sống suốt thời gian đẩy việc vào executor, và tách method ra
     * trong cùng class thì proxy bị bỏ qua (bẫy self-invocation đã ghi ở
     * {@code SourceSyncRunService}).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE KnowledgeSource s
               SET s.nextSyncAt = :nextSyncAt
             WHERE s.id = :id
               AND s.autoSyncEnabled = true
               AND s.nextSyncAt IS NOT NULL
               AND s.nextSyncAt <= :now
            """)
    int claimForAutoSync(@Param("id") String id, @Param("now") LocalDateTime now,
            @Param("nextSyncAt") LocalDateTime nextSyncAt);
}
