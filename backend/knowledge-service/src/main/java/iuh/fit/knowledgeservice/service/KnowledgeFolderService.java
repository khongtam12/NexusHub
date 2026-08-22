package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateFolderRequest;
import iuh.fit.knowledgeservice.dto.request.MoveFolderRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateFolderRequest;
import iuh.fit.knowledgeservice.dto.response.FolderResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

// Epic 1.1 (knowledge-feature-plan-v0.1.md). Ràng buộc "folder tối đa 10
// sub-folder" (knowledge-schema-v0.1.md §2.1) đọc là GIỚI HẠN ĐỘ SÂU LỒNG
// NHAU (depth <= 10), không phải số con trực tiếp -- validate ở đây, không
// phải CHECK constraint DB, để trả lỗi rõ ràng thay vì lỗi SQL thô.
@Service
public class KnowledgeFolderService {
    private static final int MAX_DEPTH = 10;

    private final KnowledgeFolderRepository folderRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeMapper mapper;

    public KnowledgeFolderService(KnowledgeFolderRepository folderRepository,
            KnowledgeContentRepository contentRepository, KnowledgeMapper mapper) {
        this.folderRepository = folderRepository;
        this.contentRepository = contentRepository;
        this.mapper = mapper;
    }

    @Transactional
    public FolderResponse createFolder(String tenantId, String userId, CreateFolderRequest request) {
        int depth = 0;
        if (request.getParentId() != null) {
            KnowledgeFolder parent = requireFolder(tenantId, request.getParentId());
            depth = parent.getDepth() + 1;
            if (depth > MAX_DEPTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Folder depth exceeds max allowed (" + MAX_DEPTH + ")");
            }
        }
        KnowledgeFolder folder = KnowledgeFolder.builder()
                .tenantId(tenantId)
                .parentId(request.getParentId())
                .name(request.getName())
                .sortOrder(request.getSortOrder() != null ? request.getSortOrder() : 0)
                .depth(depth)
                .createdBy(userId)
                .build();
        return mapper.toFolderResponse(folderRepository.save(folder));
    }

    @Transactional(readOnly = true)
    public List<FolderResponse> listFolders(String tenantId, String parentId) {
        return folderRepository.findByTenantIdAndParentId(tenantId, parentId).stream()
                .map(mapper::toFolderResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public FolderResponse getFolder(String tenantId, String id) {
        return mapper.toFolderResponse(requireFolder(tenantId, id));
    }

    @Transactional
    public FolderResponse updateFolder(String tenantId, String id, UpdateFolderRequest request) {
        KnowledgeFolder folder = requireFolder(tenantId, id);
        if (request.getName() != null) {
            folder.setName(request.getName());
        }
        if (request.getSortOrder() != null) {
            folder.setSortOrder(request.getSortOrder());
        }
        return mapper.toFolderResponse(folderRepository.save(folder));
    }

    // Di chuyển 1 folder sang cha khác -- tính lại depth cho chính nó VÀ toàn
    // bộ cây con. Nếu bất kỳ nhánh con nào vượt MAX_DEPTH sau khi move, từ
    // chối cả thao tác (không move một phần) -- đúng quy tắc đã chốt ở
    // knowledge-schema-v0.1.md §2.1.
    @Transactional
    public FolderResponse moveFolder(String tenantId, String id, MoveFolderRequest request) {
        KnowledgeFolder folder = requireFolder(tenantId, id);
        String newParentId = request.getNewParentId();

        if (newParentId != null && newParentId.equals(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot move a folder into itself");
        }

        int newDepth = 0;
        if (newParentId != null) {
            KnowledgeFolder newParent = requireFolder(tenantId, newParentId);
            newDepth = newParent.getDepth() + 1;
        }
        int delta = newDepth - folder.getDepth();

        List<KnowledgeFolder> subtree = collectSubtree(tenantId, folder);
        if (newParentId != null && subtree.stream().anyMatch(f -> f.getId().equals(newParentId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot move a folder into its own descendant");
        }
        for (KnowledgeFolder f : subtree) {
            if (f.getDepth() + delta > MAX_DEPTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Move would exceed max folder depth (" + MAX_DEPTH + ") for descendant " + f.getId());
            }
        }

        for (KnowledgeFolder f : subtree) {
            f.setDepth(f.getDepth() + delta);
        }
        folder.setParentId(newParentId);
        folderRepository.saveAll(subtree);
        return mapper.toFolderResponse(folder);
    }

    @Transactional
    public void deleteFolder(String tenantId, String id) {
        KnowledgeFolder folder = requireFolder(tenantId, id);
        boolean hasChildren = !folderRepository.findByTenantIdAndParentId(tenantId, id).isEmpty();
        boolean hasContent = !contentRepository.findByTenantIdAndFolderId(tenantId, id).isEmpty();
        if (hasChildren || hasContent) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Folder is not empty -- move or delete its sub-folders/content first");
        }
        folderRepository.delete(folder);
    }

    private KnowledgeFolder requireFolder(String tenantId, String id) {
        return folderRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Folder not found: " + id));
    }

    // BFS toàn bộ cây con (bao gồm chính folder truyền vào).
    private List<KnowledgeFolder> collectSubtree(String tenantId, KnowledgeFolder root) {
        List<KnowledgeFolder> result = new ArrayList<>();
        Deque<KnowledgeFolder> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            KnowledgeFolder current = queue.poll();
            result.add(current);
            queue.addAll(folderRepository.findByTenantIdAndParentId(tenantId, current.getId()));
        }
        return result;
    }
}
