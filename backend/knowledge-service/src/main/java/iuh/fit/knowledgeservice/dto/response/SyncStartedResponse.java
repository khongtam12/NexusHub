package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
// thay SyncResultResponse cho POST /sources/{id}/sync: crawl giờ chạy nền
// nên tại thời điểm trả response CHƯA có kết quả nào để báo. Client dùng
// runId để poll GET /sources/{id}/runs/{runId}.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SyncStartedResponse {
    private String runId;
    private String message;
}
