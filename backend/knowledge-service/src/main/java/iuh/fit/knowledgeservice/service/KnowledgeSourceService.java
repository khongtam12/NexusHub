package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteSourceResponse;
import iuh.fit.knowledgeservice.dto.response.SourcePageResponse;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SyncStartedResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import iuh.fit.knowledgeservice.service.connector.GithubConfig;
import iuh.fit.knowledgeservice.service.crawl.CrawlConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
public class KnowledgeSourceService {
    static final int MIN_SYNC_INTERVAL_MINUTES = 15;
    static final int MAX_SYNC_INTERVAL_MINUTES = 60 * 24 * 30;
    private static final Set<String> SOURCE_SORT_FIELDS = Set.of(
            "name", "createdAt", "lastSyncedAt", "syncStatus");

    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeFolderRepository folderRepository;
    private final KnowledgeContentService contentService;
    private final StorageServiceClient storageServiceClient;
    private final SourceSyncRunService runService;
    private final SourceSyncRunRepository runRepository;
    private final SourceSyncRunner syncRunner;
    private final KnowledgeMapper mapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeSourceService(KnowledgeSourceRepository sourceRepository,
            KnowledgeContentRepository contentRepository, KnowledgeFolderRepository folderRepository,
            KnowledgeContentService contentService,
            StorageServiceClient storageServiceClient, SourceSyncRunService runService,
            SourceSyncRunRepository runRepository, SourceSyncRunner syncRunner, KnowledgeMapper mapper) {
        this.sourceRepository = sourceRepository;
        this.contentRepository = contentRepository;
        this.folderRepository = folderRepository;
        this.contentService = contentService;
        this.storageServiceClient = storageServiceClient;
        this.runService = runService;
        this.runRepository = runRepository;
        this.syncRunner = syncRunner;
        this.mapper = mapper;
    }

    @Transactional
    public SourceResponse createSource(String tenantId, CreateSourceRequest request) {
        String displayName = requireSourceName(request.getName());
        String normalizedName = KnowledgeSource.normalizeName(displayName);
        rejectDuplicateName(tenantId, request.getConnectorKind(), normalizedName, null, displayName);
        KnowledgeSource source = KnowledgeSource.builder()
                .tenantId(tenantId)
                .connectorKind(request.getConnectorKind())
                .name(displayName)
                .normalizedName(normalizedName)
                .config(request.getConfig())
                .contentType(request.getContentType() != null ? request.getContentType() : ContentType.PUBLIC_ARTICLE)
                .folder(folderReference(request.getFolderId()))
                .autoPublish(Boolean.TRUE.equals(request.getAutoPublish()))
                .defaultFinEnabled(Boolean.TRUE.equals(request.getDefaultFinEnabled()))
                .defaultCopilotEnabled(Boolean.TRUE.equals(request.getDefaultCopilotEnabled()))
                .build();
        applyAutoSyncSettings(source, request.getAutoSyncEnabled(), request.getSyncIntervalMinutes());
        try {
            KnowledgeSource saved = sourceRepository.save(source);
            sourceRepository.flush();
            return mapper.toSourceResponse(saved);
        } catch (DataIntegrityViolationException exception) {
            if (isDuplicateNameViolation(exception)) {
                throw duplicateName(displayName);
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public List<SourceResponse> listSources(String tenantId) {
        return sourceRepository.findByTenantId(tenantId).stream()
                .map(source -> toSourceResponse(tenantId, source))
                .toList();
    }

    @Transactional(readOnly = true)
    public SourcePageResponse searchSources(String tenantId, String q, ConnectorKind connectorKind,
            SourceSyncStatus syncStatus, int page, int size, String sort) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        Pageable pageable = PageRequest.of(safePage, safeSize, resolveSourceSort(sort));

        Specification<KnowledgeSource> specification = (root, query, builder) -> {
            var predicate = builder.equal(root.get("tenantId"), tenantId);
            if (q != null && !q.isBlank()) {
                predicate = builder.and(predicate,
                        builder.like(builder.lower(root.get("name")), "%" + q.trim().toLowerCase() + "%"));
            }
            if (connectorKind != null) {
                predicate = builder.and(predicate, builder.equal(root.get("connectorKind"), connectorKind));
            }
            if (syncStatus != null) {
                predicate = builder.and(predicate, builder.equal(root.get("syncStatus"), syncStatus));
            }
            return predicate;
        };

        Page<KnowledgeSource> result = sourceRepository.findAll(specification, pageable);
        return SourcePageResponse.builder()
                .items(result.getContent().stream().map(source -> toSourceResponse(tenantId, source)).toList())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .allSourceCount(sourceRepository.countByTenantId(tenantId))
                .readySourceCount(sourceRepository.countByTenantIdAndSyncStatus(
                        tenantId, SourceSyncStatus.ACTIVE))
                .syncingSourceCount(sourceRepository.countByTenantIdAndSyncStatus(
                        tenantId, SourceSyncStatus.UNVERIFIED))
                .warningSourceCount(sourceRepository.countByTenantIdAndSyncStatus(
                        tenantId, SourceSyncStatus.BROKEN))
                .build();
    }

    private Sort resolveSourceSort(String rawSort) {
        String[] parts = rawSort == null ? new String[0] : rawSort.split(",", 2);
        String field = parts.length > 0 && SOURCE_SORT_FIELDS.contains(parts[0])
                ? parts[0]
                : "lastSyncedAt";
        Sort.Direction direction = parts.length > 1 && "asc".equalsIgnoreCase(parts[1])
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(direction, field).and(Sort.by(Sort.Direction.DESC, "id"));
    }

    @Transactional
    public SourceResponse updateSource(String tenantId, String id, UpdateSourceRequest request) {
        return updateSource(tenantId, id, request, "system");
    }

    @Transactional
    public SourceResponse updateSource(String tenantId, String id, UpdateSourceRequest request, String userId) {
        KnowledgeSource source = requireSource(tenantId, id);
        boolean pdfNameChanged = source.getConnectorKind() == ConnectorKind.PDF_UPLOAD
                && request.getName() != null
                && !Objects.equals(source.getName(), request.getName().trim());
        if (request.getName() != null) {
            String displayName = requireSourceName(request.getName());
            String normalizedName = KnowledgeSource.normalizeName(displayName);
            rejectDuplicateName(
                    tenantId, source.getConnectorKind(), normalizedName, source.getId(), displayName);
            source.setName(displayName);
            source.setNormalizedName(normalizedName);
        }
        if (request.getConfig() != null) {
            source.setConfig(request.getConfig());
        }
        if (Boolean.TRUE.equals(request.getClearFolder())) {
            source.setFolder(null);
        } else if (request.getFolderId() != null) {
            source.setFolder(folderReference(request.getFolderId()));
        }
        if (request.getAutoPublish() != null) {
            source.setAutoPublish(request.getAutoPublish());
        }
        if (request.getDefaultFinEnabled() != null) {
            source.setDefaultFinEnabled(request.getDefaultFinEnabled());
        }
        if (request.getDefaultCopilotEnabled() != null) {
            source.setDefaultCopilotEnabled(request.getDefaultCopilotEnabled());
        }
        applyAutoSyncSettings(source, request.getAutoSyncEnabled(), request.getSyncIntervalMinutes());
        KnowledgeSource saved;
        try {
            saved = sourceRepository.save(source);
            sourceRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            if (isDuplicateNameViolation(exception)) {
                throw duplicateName(source.getName());
            }
            throw exception;
        }

        if (pdfNameChanged) {
            String actor = userId == null || userId.isBlank() ? "system" : userId;
            for (KnowledgeContent content : contentRepository.findByTenantIdAndSourceId(tenantId, saved.getId())) {
                if (!Objects.equals(content.getTitle(), saved.getName())) {
                    contentService.updateContent(
                            tenantId,
                            content.getId(),
                            UpdateContentRequest.builder()
                                    .title(saved.getName())
                                    .build(),
                            actor);
                }
            }
        }

        return toSourceResponse(tenantId, saved);
    }

    private SourceResponse toSourceResponse(String tenantId, KnowledgeSource source) {
        SourceResponse response = mapper.toSourceResponse(source);
        response.setPendingChangeCount(
                contentRepository.countByTenantIdAndSourceIdAndPendingHashIsNotNull(tenantId, source.getId()));
        if (response.getLastContentId() == null) {
            contentRepository.findFirstByTenantIdAndSourceIdOrderByUpdatedAtDesc(tenantId, source.getId())
                    .ifPresent(content -> response.setLastContentId(content.getId()));
        }
        return response;
    }

    private String requireSourceName(String rawName) {
        String displayName = rawName == null ? "" : rawName.trim().replaceAll("\\s+", " ");
        if (displayName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source name is required");
        }
        return displayName;
    }

    private void rejectDuplicateName(String tenantId, ConnectorKind connectorKind,
            String normalizedName, String sourceId, String displayName) {
        if (connectorKind == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Connector kind is required");
        }
        boolean exists = sourceId == null
                ? sourceRepository.existsByTenantIdAndConnectorKindAndNormalizedName(
                        tenantId, connectorKind, normalizedName)
                : sourceRepository.existsByTenantIdAndConnectorKindAndNormalizedNameAndIdNot(
                        tenantId, connectorKind, normalizedName, sourceId);
        if (exists) {
            throw duplicateName(displayName);
        }
    }

    private ResponseStatusException duplicateName(String displayName) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "A source named \"" + displayName + "\" already exists for this source type");
    }

    private boolean isDuplicateNameViolation(Throwable error) {
        Throwable current = error;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.contains("uq_ksource_tenant_kind_normalized_name")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void applyAutoSyncSettings(KnowledgeSource source, Boolean autoSyncEnabled, Integer intervalMinutes) {
        if (intervalMinutes != null) {
            if (intervalMinutes < MIN_SYNC_INTERVAL_MINUTES || intervalMinutes > MAX_SYNC_INTERVAL_MINUTES) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "syncIntervalMinutes phải trong khoảng " + MIN_SYNC_INTERVAL_MINUTES + ".."
                                + MAX_SYNC_INTERVAL_MINUTES + " (nhận được: " + intervalMinutes + ")");
            }
            source.setSyncIntervalMinutes(intervalMinutes);
        }

        if (autoSyncEnabled == null) {
            return;
        }
        if (!autoSyncEnabled) {
            source.setAutoSyncEnabled(false);
            source.setNextSyncAt(null);
            return;
        }

        Integer effectiveInterval = source.getSyncIntervalMinutes();
        if (effectiveInterval == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Bật autoSyncEnabled phải kèm syncIntervalMinutes");
        }
        if (!source.isAutoSyncEnabled() || source.getNextSyncAt() == null) {
            long spreadSeconds = ThreadLocalRandom.current().nextLong(1, effectiveInterval * 60L);
            source.setNextSyncAt(LocalDateTime.now().plusSeconds(spreadSeconds));
        }
        source.setAutoSyncEnabled(true);
    }

    @Transactional
    public DeleteSourceResponse deleteSource(String tenantId, String id, boolean deleteContents) {
        KnowledgeSource source = requireSource(tenantId, id);
        List<KnowledgeContent> existingContents = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId());

        if (!deleteContents) {
            runRepository.deleteBySourceId(source.getId());
            sourceRepository.delete(source);
            return DeleteSourceResponse.builder()
                    .orphanedContentCount(existingContents.size())
                    .deletedContentCount(0)
                    .build();
        }

        for (KnowledgeContent content : existingContents) {
            contentService.deleteContent(tenantId, content.getId());
        }
        if (source.getConnectorKind() == ConnectorKind.PDF_UPLOAD) {
            deleteSourceFileIfPresent(source);
        }
        runRepository.deleteBySourceId(source.getId());
        sourceRepository.delete(source);

        return DeleteSourceResponse.builder()
                .orphanedContentCount(0)
                .deletedContentCount(existingContents.size())
                .build();
    }

    // getReferenceById -- chỉ cần khoá ngoại để ghi, không nạp cả folder (tránh
    // 1 SELECT thừa). Không validate folder có tồn tại hay không: giữ đúng hành
    // vi cũ khi folder_id còn là String tự do.
    private KnowledgeFolder folderReference(String folderId) {
        return folderId != null ? folderRepository.getReferenceById(folderId) : null;
    }

    private void deleteSourceFileIfPresent(KnowledgeSource source) {
        try {
            JsonNode node = objectMapper.readTree(source.getConfig());
            String fileUrl = node.path("fileUrl").asText(null);
            if (fileUrl != null && !fileUrl.isBlank()) {
                storageServiceClient.deleteFile(deriveS3KeyFromUrl(fileUrl));
            }
        } catch (Exception e) {
            log.warn("Không xoá được file S3 cho source {}: {}", source.getId(), e.getMessage());
        }
    }

    private String deriveS3KeyFromUrl(String fileUrl) {
        String path = URI.create(fileUrl).getPath();
        return path.startsWith("/") ? path.substring(1) : path;
    }

    public SyncStartedResponse startSync(String tenantId, String id, String userId) {
        KnowledgeSource source = requireSource(tenantId, id);

        if (source.getConnectorKind() == ConnectorKind.WEBSITE_CRAWL) {
            CrawlConfig.parse(objectMapper, source.getConfig());
        } else if (source.getConnectorKind() == ConnectorKind.GITHUB) {
            GithubConfig.parse(objectMapper, source.getConfig());
        }

        if (runService.hasActiveRun(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Source đang có lần sync chạy dở -- đợi xong rồi thử lại");
        }

        String runId = runService.createPendingRun(tenantId, id, userId);
        syncRunner.run(runId, tenantId, id, userId);
        return SyncStartedResponse.builder()
                .runId(runId)
                .message("Đã nhận yêu cầu đồng bộ, đang chạy nền")
                .build();
    }

    private KnowledgeSource requireSource(String tenantId, String id) {
        return sourceRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found: " + id));
    }
}
