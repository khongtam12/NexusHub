package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.ContentCountResponse;
import iuh.fit.knowledgeservice.service.KnowledgeContentStatsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3.3) -- chặn cứng F2 (trang
// Sources). Không gắn quyền riêng (§3.3: "ai vào được Knowledge Hub thì thấy
// được số đếm, giống Intercom") -- khác knowledge:view_analytics vốn dành
// cho báo cáo hiệu suất, không phải điều hướng cơ bản.
@RestController
@RequestMapping("/api/v1/knowledge/stats")
public class KnowledgeStatsController {
    private final KnowledgeContentStatsService statsService;

    public KnowledgeStatsController(KnowledgeContentStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/content-counts")
    public ResponseEntity<List<ContentCountResponse>> contentCounts(@RequestHeader("X-Tenant-Id") String tenantId) {
        return ResponseEntity.ok(statsService.contentCounts(tenantId));
    }
}
