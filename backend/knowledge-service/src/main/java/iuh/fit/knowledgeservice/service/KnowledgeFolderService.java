package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateFolderRequest;
import iuh.fit.knowledgeservice.dto.request.MoveFolderRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateFolderRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteFolderResponse;
import iuh.fit.knowledgeservice.dto.response.FolderResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class KnowledgeFolderService {
    private static final int MAX_DEPTH = 10;
    static final int MAX_DESCRIPTION_LENGTH = 200;
    /** Icon keys are chosen from the web app's list; only their shape is checked here. */
    private static final Pattern ICON_KEY = Pattern.compile("[a-z0-9-]{1,40}");

    private final KnowledgeFolderRepository folderRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeContentService contentService;
    private final KnowledgeMapper mapper;

    public KnowledgeFolderService(KnowledgeFolderRepository folderRepository,
            KnowledgeContentRepository contentRepository, KnowledgeSourceRepository sourceRepository,
            KnowledgeContentService contentService, KnowledgeMapper mapper) {
        this.folderRepository = folderRepository;
        this.contentRepository = contentRepository;
        this.sourceRepository = sourceRepository;
        this.contentService = contentService;
        this.mapper = mapper;
    }

    @Transactional
    public FolderResponse createFolder(String tenantId, String userId, CreateFolderRequest request) {
        KnowledgeFolder parent = null;
        int depth = 0;
        if (request.getParentId() != null) {
            parent = requireFolder(tenantId, request.getParentId());
            depth = parent.getDepth() + 1;
            if (depth > MAX_DEPTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Folder depth exceeds max allowed (" + MAX_DEPTH + ")");
            }
        }
        KnowledgeFolder folder = KnowledgeFolder.builder()
                .tenantId(tenantId)
                .parent(parent)
                .name(request.getName())
                .description(normalizeDescription(request.getDescription()))
                .icon(normalizeIcon(request.getIcon()))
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
        // null leaves a field as it is; an empty string clears it.
        if (request.getDescription() != null) {
            folder.setDescription(normalizeDescription(request.getDescription()));
        }
        if (request.getIcon() != null) {
            folder.setIcon(normalizeIcon(request.getIcon()));
        }
        return mapper.toFolderResponse(folderRepository.save(folder));
    }

    @Transactional
    public FolderResponse moveFolder(String tenantId, String id, MoveFolderRequest request) {
        KnowledgeFolder folder = requireFolder(tenantId, id);
        String newParentId = request.getNewParentId();

        if (newParentId != null && newParentId.equals(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot move a folder into itself");
        }

        KnowledgeFolder newParent = null;
        int newDepth = 0;
        if (newParentId != null) {
            newParent = requireFolder(tenantId, newParentId);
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
        folder.setParent(newParent);
        folderRepository.saveAll(subtree);
        return mapper.toFolderResponse(folder);
    }

    @Transactional
    public DeleteFolderResponse deleteFolder(String tenantId, String id, boolean cascade) {
        KnowledgeFolder folder = requireFolder(tenantId, id);

        if (!cascade) {
            int childCount = folderRepository.findByTenantIdAndParentId(tenantId, id).size();
            int contentCount = contentRepository.findByTenantIdAndFolderId(tenantId, id).size();
            if (childCount > 0 || contentCount > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, String.format(
                        "Folder is not empty (%d sub-folder(s), %d content item(s)) -- move or delete them first",
                        childCount, contentCount));
            }
            int detachedSources = detachSourcesFrom(tenantId, List.of(id));
            folderRepository.delete(folder);
            return DeleteFolderResponse.builder()
                    .deletedFolderCount(1)
                    .deletedContentCount(0)
                    .detachedSourceCount(detachedSources)
                    .build();
        }

        List<KnowledgeFolder> subtree = collectSubtree(tenantId, folder);
        List<String> subtreeIds = subtree.stream().map(KnowledgeFolder::getId).toList();
        List<KnowledgeContent> allContent = contentRepository.findByTenantIdAndFolderIdIn(tenantId, subtreeIds);

        List<KnowledgeContent> blocking = allContent.stream()
                .filter(c -> c.getStatus() != ContentStatus.DRAFT)
                .toList();
        if (!blocking.isEmpty()) {
            String sample = blocking.stream()
                    .limit(3)
                    .map(c -> "\"" + c.getTitle() + "\" [" + c.getStatus() + "]")
                    .collect(Collectors.joining(", "));
            throw new ResponseStatusException(HttpStatus.CONFLICT, String.format(
                    "Cannot cascade delete: %d non-draft item(s) block deletion (%s%s) -- delete or move them individually first",
                    blocking.size(), sample, blocking.size() > 3 ? ", ..." : ""));
        }

        for (KnowledgeContent content : allContent) {
            contentService.deleteContent(tenantId, content.getId());
        }
        int detachedSources = detachSourcesFrom(tenantId, subtreeIds);
        List<KnowledgeFolder> deletionOrder = subtree.stream()
                .sorted(Comparator.comparingInt(KnowledgeFolder::getDepth).reversed())
                .toList();
        folderRepository.deleteAll(deletionOrder);

        return DeleteFolderResponse.builder()
                .deletedFolderCount(subtree.size())
                .deletedContentCount(allContent.size())
                .detachedSourceCount(detachedSources)
                .build();
    }

    // Source KHÔNG bị xoá theo folder -- nó chỉ trỏ tới folder như nơi xếp
    // content đồng bộ về, không thuộc sở hữu của folder. Trước đây bước này bị
    // bỏ sót nên xoá folder để lại source.folder_id trỏ tới hàng đã biến mất.
    // Gỡ liên kết tương đương updateSource(clearFolder=true): source vẫn chạy,
    // content đồng bộ về sau sẽ không nằm trong folder nào.
    private int detachSourcesFrom(String tenantId, List<String> folderIds) {
        List<KnowledgeSource> attached = sourceRepository.findByTenantIdAndFolderIdIn(tenantId, folderIds);
        if (attached.isEmpty()) {
            return 0;
        }
        attached.forEach(source -> source.setFolder(null));
        sourceRepository.saveAll(attached);
        return attached.size();
    }

    private KnowledgeFolder requireFolder(String tenantId, String id) {
        return folderRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Folder not found: " + id));
    }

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

    static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String trimmed = description.trim().replaceAll("\\s+", " ");
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Description must be at most " + MAX_DESCRIPTION_LENGTH + " characters");
        }
        return trimmed;
    }

    static String normalizeIcon(String icon) {
        if (icon == null || icon.isBlank()) {
            return null;
        }
        String trimmed = icon.trim();
        if (!ICON_KEY.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid icon");
        }
        return trimmed;
    }
}
