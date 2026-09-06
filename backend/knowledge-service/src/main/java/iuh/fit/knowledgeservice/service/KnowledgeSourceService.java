package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteSourceResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
public class KnowledgeSourceService {
    static final int MIN_SYNC_INTERVAL_MINUTES = 15;
    static final int MAX_SYNC_INTERVAL_MINUTES = 60 * 24 * 30;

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
        KnowledgeSource source = KnowledgeSource.builder()
                .tenantId(tenantId)
                .connectorKind(request.getConnectorKind())
                .name(request.getName())
                .config(request.getConfig())
                .contentType(request.getContentType() != null ? request.getContentType() : ContentType.PUBLIC_ARTICLE)
                .folder(folderReference(request.getFolderId()))
                .autoPublish(Boolean.TRUE.equals(request.getAutoPublish()))
                .defaultFinEnabled(Boolean.TRUE.equals(request.getDefaultFinEnabled()))
                .defaultCopilotEnabled(Boolean.TRUE.equals(request.getDefaultCopilotEnabled()))
                .build();
        applyAutoSyncSettings(source, request.getAutoSyncEnabled(), request.getSyncIntervalMinutes());
        return mapper.toSourceResponse(sourceRepository.save(source));
    }

    @Transactional(readOnly = true)
    public List<SourceResponse> listSources(String tenantId) {
        return sourceRepository.findByTenantId(tenantId).stream()
                .map(source -> {
                    SourceResponse response = mapper.toSourceResponse(source);
                    response.setPendingChangeCount(
                            contentRepository.countByTenantIdAndSourceIdAndPendingHashIsNotNull(
                                    tenantId, source.getId()));
                    return response;
                })
                .toList();
    }

    @Transactional
    public SourceResponse updateSource(String tenantId, String id, UpdateSourceRequest request) {
        KnowledgeSource source = requireSource(tenantId, id);
        if (request.getName() != null) {
            source.setName(request.getName());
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
        return mapper.toSourceResponse(sourceRepository.save(source));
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
