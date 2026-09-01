package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;

/**
 * Giai đoạn B3 (knowledge-b3-source-connector-interface-plan-v0.1.md, D1) --
 * thân xử lý riêng của MỘT loại connector, tách ra khỏi {@code SourceSyncRunner}
 * để thêm connector mới (GitHub, Google Drive...) không phải sửa orchestrator.
 *
 * <p>Bean implement interface này chỉ lo phần "lấy nội dung ở đâu, lấy như
 * thế nào" -- claim run, phân loại SUCCEEDED/PARTIAL/FAILED, circuit breaker
 * (H3), và gọi {@code finishOk} vẫn thuộc về {@code SourceSyncRunner}, dùng
 * chung cho mọi connector.
 */
public interface SourceConnector {

    /** Loại connector mà bean này xử lý -- dùng để {@code SourceSyncRunner} dispatch. */
    ConnectorKind kind();

    /**
     * Đồng bộ toàn bộ nội dung của 1 source thuộc connector này. Cài đặt PHẢI
     * tự điền {@code counters} (found/skipped/created/updated/...) và tự gọi
     * {@code upserter.upsertPage(...)} cho từng đơn vị nội dung tìm được.
     *
     * <p>Lỗi ở TỪNG đơn vị nội dung lẻ (1 trang, 1 file) phải được NUỐT bên
     * trong -- đếm vào {@code counters.failed}, không ném ra ngoài. 1 đơn vị
     * lỗi không được phép làm sập cả run (đúng bất biến hiện có của
     * {@code syncWebsite}). Chỉ ném {@link Exception} cho lỗi CẤP NGUỒN (config
     * thiếu field bắt buộc, discovery không kết nối được gì) -- ném ra đây
     * nghĩa là {@code SourceSyncRunner} sẽ đánh dấu cả run FAILED.
     *
     * @return lỗi của đơn vị nội dung ĐẦU TIÊN gặp phải, để hiển thị cùng
     *         trạng thái PARTIAL/FAILED; {@code null} nếu không có lỗi nào.
     */
    String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception;

    /**
     * Cộng dồn kết quả upsert 1 đơn vị nội dung vào {@code counters} -- dùng
     * chung cho mọi connector, tách khỏi {@code SourceSyncRunner} cùng lúc
     * với phần dispatch (trước là {@code applyOutcome} private của nó).
     */
    default void applyOutcome(SourceSyncRunService.RunCounters counters, SourceContentUpserter.PageOutcome outcome) {
        switch (outcome) {
            case CREATED -> counters.created++;
            case UPDATED -> counters.updated++;
            case SKIPPED_UNCHANGED -> counters.unchanged++;
            case SKIPPED_ALREADY_PUBLISHED -> {
                counters.skipped++;
                counters.changedButSkipped++;
            }
        }
    }
}
