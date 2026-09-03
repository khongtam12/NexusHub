package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.SourceSyncRun;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SourceSyncRunRepository extends JpaRepository<SourceSyncRun, String> {

    List<SourceSyncRun> findBySourceIdOrderByCreatedAtDesc(String sourceId, Pageable pageable);

    Optional<SourceSyncRun> findByIdAndTenantId(String id, String tenantId);

    // Chặn 2 lần sync chồng nhau trên cùng 1 source (§4.5 v0.1 -- POST /sync
    // khi đang RUNNING trả 409).
    boolean existsBySourceIdAndStatusIn(String sourceId, List<SourceSyncRunStatus> statuses);

    /**
     * Xoá lịch sử run khi xoá nguồn. Không có FK cascade giữa 2 bảng (cột
     * {@code source_id} chỉ là id trần), nên không xoá tay ở đây thì mỗi lần
     * xoá nguồn để lại một nhúm dòng không ai đọc được nữa -- cùng lớp lỗi
     * "content mồ côi" mà C3 đã chữa cho {@code knowledge_contents}, chỉ là
     * lần này ở bảng {@code source_sync_runs} do D5 thêm vào sau.
     */
    void deleteBySourceId(String sourceId);

    /**
     * Giai đoạn D6 (§4.5 v0.1) -- claim ở TẦNG DB thay vì khoá phân tán: dự
     * án chưa có ShedLock và không đáng thêm hạ tầng cho việc này.
     *
     * <p>Trả 0 dòng nghĩa là instance khác đã giành được run này -> instance
     * hiện tại bỏ qua, KHÔNG log lỗi (đó là hành vi đúng, không phải sự cố).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SourceSyncRun r
               SET r.status = iuh.fit.knowledgeservice.model.SourceSyncRunStatus.RUNNING,
                   r.startedAt = :now
             WHERE r.id = :runId
               AND r.status = iuh.fit.knowledgeservice.model.SourceSyncRunStatus.PENDING
            """)
    int claimRun(@Param("runId") String runId, @Param("now") LocalDateTime now);
}
