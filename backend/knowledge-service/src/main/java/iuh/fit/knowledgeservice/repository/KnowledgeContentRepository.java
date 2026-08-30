package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

// JpaSpecificationExecutor -- Epic 1.6 (search/filter, knowledge-api-contract-v0.1.md §1).
public interface KnowledgeContentRepository extends JpaRepository<KnowledgeContent, String>,
        JpaSpecificationExecutor<KnowledgeContent> {
    Optional<KnowledgeContent> findByIdAndTenantId(String id, String tenantId);

    List<KnowledgeContent> findByTenantId(String tenantId);

    List<KnowledgeContent> findByTenantIdAndFolderId(String tenantId, String folderId);

    List<KnowledgeContent> findByTenantIdAndStatus(String tenantId, ContentStatus status);

    List<KnowledgeContent> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    List<KnowledgeContent> findByTenantIdAndTranslationGroupId(String tenantId, String translationGroupId);

    // Epic 5.2 (Help Center, public) -- 4 điều kiện PHẢI khớp đủ mới lộ ra
    // khách vãng lai: đúng tenant, đúng loại PUBLIC_ARTICLE (không phải
    // INTERNAL_ARTICLE/SNIPPET), đã PUBLISHED, và cờ helpcenterEnabled bật.
    List<KnowledgeContent> findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
            String tenantId, ContentType type, ContentStatus status);

    Optional<KnowledgeContent> findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
            String id, String tenantId, ContentType type, ContentStatus status);

    // Epic 6 -- knowledge-epic6-external-sync-plan-v0.1.md §3, tìm content
    // đã tạo từ 1 nguồn để quyết định tạo mới hay cập nhật lúc sync.
    //
    // Giai đoạn D1 (knowledge-w1-master-execution-plan-v1.0.md) -- đổi
    // Optional -> List: 1 source giờ sinh ra N content (1 trang web = 1
    // content), không còn quan hệ 1-1. Dùng cho xoá source (C3) và đếm.
    List<KnowledgeContent> findByTenantIdAndSourceId(String tenantId, String sourceId);

    // Giai đoạn D1 -- khoá nghiệp vụ thật của content sinh từ source. Dùng ở
    // nhánh upsert từng trang (SourceContentUpserter).
    Optional<KnowledgeContent> findByTenantIdAndSourceIdAndExternalRef(
            String tenantId, String sourceId, String externalRef);

    // Giai đoạn D1 -- luật backfill dữ liệu cũ (§4.1 v0.1, RỦI RO #1): content
    // import từ trước W1 có external_ref = NULL. Không có nhánh này thì lần
    // sync đầu sau nâng cấp sẽ TẠO BẢN TRÙNG thay vì cập nhật tại chỗ. Chỉ
    // lấy bản CŨ NHẤT và chỉ dùng cho trang đầu tiên của mỗi source.
    Optional<KnowledgeContent> findFirstByTenantIdAndSourceIdAndExternalRefIsNullOrderByCreatedAtAsc(
            String tenantId, String sourceId);

    // Giai đoạn G0.3 (§DEC-1) -- badge "N trang đã thay đổi trên nguồn" ở
    // trang chi tiết nguồn (E6). pendingHash != null nghĩa là còn lệch, xem
    // javadoc KnowledgeContent.pendingHash.
    long countByTenantIdAndSourceIdAndPendingHashIsNotNull(String tenantId, String sourceId);

    // B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3) -- 1 dòng / (type,
    // sourceId). sourceId=null gộp mọi content tạo thủ công (origin=MANUAL)
    // của loại đó vào 1 dòng; sourceId!=null tách riêng theo từng
    // KnowledgeSource (origin=IMPORT). Ngữ nghĩa đếm chốt ở §3.2: totalActive
    // bỏ ARCHIVED; 3 cột kênh chỉ đếm PUBLISHED + cờ tương ứng bật -- đúng
    // bằng tập chunk thật đang phục vụ kênh đó sau B0. helpcenterCount thêm
    // điều kiện type=PUBLIC_ARTICLE tường minh dù B1.2 đã chặn ghi sai --
    // phòng dữ liệu cũ trước khi B1.2 có hiệu lực.
    @Query("""
            SELECT c.type AS type, c.sourceId AS sourceId,
                   SUM(CASE WHEN c.status <> iuh.fit.knowledgeservice.model.ContentStatus.ARCHIVED THEN 1L ELSE 0L END) AS totalActive,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.finEnabled = true THEN 1L ELSE 0L END) AS finCount,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.copilotEnabled = true THEN 1L ELSE 0L END) AS copilotCount,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.helpcenterEnabled = true AND c.type = iuh.fit.knowledgeservice.model.ContentType.PUBLIC_ARTICLE THEN 1L ELSE 0L END) AS helpcenterCount
            FROM KnowledgeContent c
            WHERE c.tenantId = :tenantId
            GROUP BY c.type, c.sourceId
            """)
    List<ContentCountProjection> countByTypeAndSource(@Param("tenantId") String tenantId);
}
