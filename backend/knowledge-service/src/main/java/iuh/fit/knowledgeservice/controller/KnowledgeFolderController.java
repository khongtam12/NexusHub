package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.CreateFolderRequest;
import iuh.fit.knowledgeservice.dto.request.MoveFolderRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateFolderRequest;
import iuh.fit.knowledgeservice.dto.response.FolderResponse;
import iuh.fit.knowledgeservice.service.KnowledgeFolderService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Route thật đứng sau /api/v1/knowledge/** đã map sẵn ở api-gateway
// (AuthorizationFilter.PATH_MODULE_MAP -> module "knowledge",
// knowledge-feature-plan-v0.1.md §3). Không tự check quyền ở đây -- tin
// tưởng gateway đã chặn ở tầng ngoài, đúng mô hình contact-service/
// conversation-service đang dùng.
@RestController
@RequestMapping("/api/v1/knowledge/folders")
public class KnowledgeFolderController {
    private final KnowledgeFolderService folderService;

    public KnowledgeFolderController(KnowledgeFolderService folderService) {
        this.folderService = folderService;
    }

    @PostMapping
    public ResponseEntity<FolderResponse> createFolder(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @RequestBody CreateFolderRequest request) {
        return ResponseEntity.ok(folderService.createFolder(tenantId, userId, request));
    }

    @GetMapping
    public ResponseEntity<List<FolderResponse>> listFolders(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String parentId) {
        return ResponseEntity.ok(folderService.listFolders(tenantId, parentId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FolderResponse> getFolder(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(folderService.getFolder(tenantId, id));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<FolderResponse> updateFolder(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestBody UpdateFolderRequest request) {
        return ResponseEntity.ok(folderService.updateFolder(tenantId, id, request));
    }

    @PostMapping("/{id}/move")
    public ResponseEntity<FolderResponse> moveFolder(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestBody MoveFolderRequest request) {
        return ResponseEntity.ok(folderService.moveFolder(tenantId, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteFolder(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        folderService.deleteFolder(tenantId, id);
        return ResponseEntity.noContent().build();
    }
}
