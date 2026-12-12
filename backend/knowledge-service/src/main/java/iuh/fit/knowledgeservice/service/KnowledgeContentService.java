package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.request.CreateTranslationRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.dto.response.PageResponse;
import iuh.fit.knowledgeservice.event.ContentChangedAction;
import iuh.fit.knowledgeservice.event.ContentChangedEvent;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.model.KnowledgeOutboxEvent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.OutboxStatus;
import iuh.fit.knowledgeservice.model.ReviewStatus;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import iuh.fit.knowledgeservice.service.plan.PlanEntitlementGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class KnowledgeContentService {
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentVersionRepository versionRepository;
    private final KnowledgeOutboxEventRepository outboxRepository;
    private final KnowledgeMapper mapper;
    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgeFolderRepository folderRepository;
    private final MediaMirrorService mediaMirrorService;
    private final ContentVersionMediaService versionMediaService;
    private final HelpCenterArticleDailyViewsRepository helpCenterViewsRepository;
    private final HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository;
    private final KnowledgeTagService knowledgeTagService;
    private final PlanEntitlementGuard planEntitlementGuard;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeContentService(KnowledgeContentRepository contentRepository,
            KnowledgeContentVersionRepository versionRepository, KnowledgeOutboxEventRepository outboxRepository,
            KnowledgeMapper mapper, KnowledgeSourceRepository sourceRepository,
            KnowledgeFolderRepository folderRepository, MediaMirrorService mediaMirrorService,
            ContentVersionMediaService versionMediaService,
            HelpCenterArticleDailyViewsRepository helpCenterViewsRepository,
            HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository,
            KnowledgeTagService knowledgeTagService) {
        this(contentRepository, versionRepository, outboxRepository, mapper, sourceRepository,
                folderRepository, mediaMirrorService, versionMediaService, helpCenterViewsRepository,
                helpCenterFeedbackRepository, knowledgeTagService, null);
    }

    @Autowired
    public KnowledgeContentService(KnowledgeContentRepository contentRepository,
            KnowledgeContentVersionRepository versionRepository, KnowledgeOutboxEventRepository outboxRepository,
            KnowledgeMapper mapper, KnowledgeSourceRepository sourceRepository,
            KnowledgeFolderRepository folderRepository, MediaMirrorService mediaMirrorService,
            ContentVersionMediaService versionMediaService,
            HelpCenterArticleDailyViewsRepository helpCenterViewsRepository,
            HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository,
            KnowledgeTagService knowledgeTagService,
            PlanEntitlementGuard planEntitlementGuard) {
        this.contentRepository = contentRepository;
        this.versionRepository = versionRepository;
        this.outboxRepository = outboxRepository;
        this.mapper = mapper;
        this.sourceRepository = sourceRepository;
        this.folderRepository = folderRepository;
        this.mediaMirrorService = mediaMirrorService;
        this.versionMediaService = versionMediaService;
        this.helpCenterViewsRepository = helpCenterViewsRepository;
        this.helpCenterFeedbackRepository = helpCenterFeedbackRepository;
        this.knowledgeTagService = knowledgeTagService;
        this.planEntitlementGuard = planEntitlementGuard;
    }

    private void requireNotOverStorageQuota(String tenantId) {
        if (planEntitlementGuard == null) {
            return;
        }
        long currentUsage = Math.max(0L, sourceRepository.sumSourceSizeBytesByTenantId(tenantId));
        planEntitlementGuard.requireQuotaCapacity(tenantId, "MAX_KB_SIZE_MB", currentUsage, 0L);
    }

    // getReferenceById -- chỉ cần khoá ngoại để ghi, không nạp cả folder (tránh
    // 1 SELECT thừa). Không validate folder có tồn tại hay không: giữ đúng hành
    // vi cũ khi folder_id còn là String tự do.
    private KnowledgeFolder folderReference(String folderId) {
        return folderId != null ? folderRepository.getReferenceById(folderId) : null;
    }

    @Transactional
    public ContentResponse createContent(String tenantId, String userId, CreateContentRequest request) {
        requireNotOverStorageQuota(tenantId);
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folder(folderReference(request.getFolderId()))
                .type(request.getType())
                .title(request.getTitle())
                .body(request.getBody())
                .visibility(Visibility.fromContentType(request.getType()))
                .authorityLevel(request.getAuthorityLevel())
                .locale(request.getLocale() != null ? request.getLocale() : "vi")
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
                .authorId(userId)
                .build();
        return toEnrichedContentResponse(contentRepository.save(content));
    }

    @Transactional
    public ContentResponse createFromGapSuggestion(String tenantId, String userId, String title, String body,
            String folderId) {
        requireNotOverStorageQuota(tenantId);
        KnowledgeFolder folder = folderId != null
                ? folderRepository.findByIdAndTenantId(folderId, tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "Folder not found: " + folderId))
                : null;
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folder(folder)
                .type(ContentType.PUBLIC_ARTICLE)
                .title(title)
                .body(body)
                .visibility(Visibility.fromContentType(ContentType.PUBLIC_ARTICLE))
                .finEnabled(true)
                .authorityLevel(AuthorityLevel.FAQ)
                .authorId(userId)
                .source(ContentSource.AGENT_ANSWER_PROMOTED)
                .reviewStatus(ReviewStatus.PENDING_REVIEW)
                .build();
        return toEnrichedContentResponse(contentRepository.save(content));
    }

    @Transactional(readOnly = true)
    public List<ContentSummaryResponse> listContent(String tenantId, String folderId) {
        List<KnowledgeContent> contents = folderId != null
                ? contentRepository.findByTenantIdAndFolderId(tenantId, folderId)
                : contentRepository.findByTenantId(tenantId);
        return toEnrichedSummaries(contents);
    }

    @Transactional(readOnly = true)
    public ContentResponse getContent(String tenantId, String id) {
        KnowledgeContent content = requireContent(tenantId, id);
        ContentResponse response = toEnrichedContentResponse(content);
        response.setAttachments(mediaMirrorService.listAttachments(content.getId()));
        return response;
    }

    @Transactional(readOnly = true)
    public List<ContentVersionResponse> listVersions(String tenantId, String contentId) {
        requireContent(tenantId, contentId);
        return versionRepository.findByContentIdOrderByCreatedAtDesc(contentId).stream()
                .map(mapper::toContentVersionResponse)
                .toList();
    }

    @Transactional
    public ContentResponse restoreVersion(String tenantId, String contentId, String versionId, String userId) {
        KnowledgeContent content = requireContent(tenantId, contentId);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot restore an archived content");
        }
        KnowledgeContentVersion target = versionRepository.findById(versionId)
                .filter(v -> v.getContent().getId().equals(contentId))
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version not found: " + versionId));

        content.setTitle(target.getTitleSnapshot());
        content.setBody(target.getBodySnapshot());
        KnowledgeContent saved = contentRepository.save(content);
        versionMediaService.restore(saved, target);
        saveVersionSnapshot(saved, VersionTrigger.RESTORE, userId);

        if (saved.getStatus() == ContentStatus.PUBLISHED) {
            publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        }

        return toEnrichedContentResponse(saved);
    }

    @Transactional
    public ContentResponse updateContent(String tenantId, String id, UpdateContentRequest request, String userId) {
        requireNotOverStorageQuota(tenantId);
        KnowledgeContent content = requireContent(tenantId, id);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot edit an archived content");
        }

        boolean touchesIndex = false;

        if (Boolean.TRUE.equals(request.getClearFolder())) {
            content.setFolder(null);
        } else if (request.getFolderId() != null) {
            content.setFolder(folderReference(request.getFolderId()));
        }
        if (request.getTitle() != null) {
            content.setTitle(request.getTitle());
            touchesIndex = true;
        }
        if (request.getBody() != null) {
            content.setBody(request.getBody());
            touchesIndex = true;
        }
        if (request.getAuthorityLevel() != null) {
            content.setAuthorityLevel(request.getAuthorityLevel());
            touchesIndex = true;
        }
        if (request.getFinEnabled() != null) {
            content.setFinEnabled(request.getFinEnabled());
            touchesIndex = true;
        }
        if (request.getCopilotEnabled() != null) {
            content.setCopilotEnabled(request.getCopilotEnabled());
            touchesIndex = true;
        }
        if (request.getHelpcenterEnabled() != null) {
            if (Boolean.TRUE.equals(request.getHelpcenterEnabled())
                    && content.getType() != ContentType.PUBLIC_ARTICLE) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "helpcenterEnabled chỉ hợp lệ với PUBLIC_ARTICLE (loại hiện tại: " + content.getType() + ")");
            }
            boolean wasEnabled = content.isHelpcenterEnabled();
            boolean willBeEnabled = request.getHelpcenterEnabled();
            if (!wasEnabled && willBeEnabled) {
                content.setHelpcenterEnabledBy(userId);
                content.setHelpcenterEnabledAt(LocalDateTime.now());
            } else if (wasEnabled && !willBeEnabled) {
                content.setHelpcenterEnabledBy(null);
                content.setHelpcenterEnabledAt(null);
            }
            content.setHelpcenterEnabled(willBeEnabled);
        }
        if (request.getLocale() != null) {
            content.setLocale(request.getLocale());
        }
        if (request.getEffectiveFrom() != null) {
            content.setEffectiveFrom(request.getEffectiveFrom());
            touchesIndex = true;
        }
        if (Boolean.TRUE.equals(request.getClearEffectiveTo())) {
            content.setEffectiveTo(null);
            touchesIndex = true;
        } else if (request.getEffectiveTo() != null) {
            content.setEffectiveTo(request.getEffectiveTo());
            touchesIndex = true;
        }

        KnowledgeContent saved = contentRepository.save(content);

        if (touchesIndex && saved.getStatus() == ContentStatus.PUBLISHED) {
            saveVersionSnapshot(saved, VersionTrigger.EDIT, userId);
            publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        }

        return toEnrichedContentResponse(saved);
    }

    @Transactional
    public ContentResponse createAutoPublished(String tenantId, String userId, KnowledgeSource source,
            String externalRef, String hash, String title, String body) {
        KnowledgeContent content = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folder(source.getFolder())
                .type(source.getContentType())
                .title(title)
                .body(body)
                .visibility(Visibility.fromContentType(source.getContentType()))
                .authorityLevel(AuthorityLevel.EXTERNAL_CONTRIBUTED)
                .source(ContentSource.IMPORT)
                .sourceId(source.getId())
                .externalRef(externalRef)
                .externalHash(hash)
                .reviewStatus(ReviewStatus.PENDING_REVIEW)
                .authorId(userId)
                .status(ContentStatus.PUBLISHED)
                .publishedAt(LocalDateTime.now())
                .finEnabled(source.isDefaultFinEnabled())
                .copilotEnabled(source.isDefaultCopilotEnabled())
                .build();
        KnowledgeContent saved = contentRepository.save(content);

        saveVersionSnapshot(saved, VersionTrigger.PUBLISH, userId);

        publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        return toEnrichedContentResponse(saved);
    }

    @Transactional
    public ContentResponse publishContent(String tenantId, String id, String userId) {
        return publishContent(tenantId, id, userId, null);
    }

    @Transactional
    public ContentResponse publishContent(String tenantId, String id, String userId, UpdateContentRequest edits) {
        requireNotOverStorageQuota(tenantId);
        KnowledgeContent content = requireContent(tenantId, id);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot publish an archived content");
        }
        if (edits != null) {
            if (edits.getTitle() != null) {
                content.setTitle(edits.getTitle());
            }
            if (edits.getBody() != null) {
                content.setBody(edits.getBody());
            }
        }
        content.setStatus(ContentStatus.PUBLISHED);
        content.setPublishedAt(LocalDateTime.now());
        // Publishing is the reviewer's decision that a crawled page is worth keeping.
        content.setQualityFlag(null);
        KnowledgeContent saved = contentRepository.save(content);

        saveVersionSnapshot(saved, VersionTrigger.PUBLISH, userId);

        publishChangedEvent(saved, ContentChangedAction.PUBLISHED);
        return toEnrichedContentResponse(saved);
    }

    @Transactional
    public ContentResponse archiveContent(String tenantId, String id) {
        KnowledgeContent content = requireContent(tenantId, id);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Content already archived");
        }
        content.setStatus(ContentStatus.ARCHIVED);
        KnowledgeContent saved = contentRepository.save(content);
        publishChangedEvent(saved, ContentChangedAction.ARCHIVED);
        return toEnrichedContentResponse(saved);
    }

    @Transactional
    public void deleteContent(String tenantId, String id) {
        KnowledgeContent content = requireContent(tenantId, id);
        versionRepository.deleteByContentId(content.getId());
        mediaMirrorService.unlinkContentMedia(content.getId());
        helpCenterViewsRepository.deleteByContentId(content.getId());
        helpCenterFeedbackRepository.deleteByContentId(content.getId());
        contentRepository.delete(content);
        publishChangedEvent(content, ContentChangedAction.DELETED);
    }

    private KnowledgeContentVersion saveVersionSnapshot(KnowledgeContent content, VersionTrigger triggerType,
            String editedBy) {
        KnowledgeContentVersion version = versionRepository.save(KnowledgeContentVersion.builder()
                .content(content)
                .titleSnapshot(content.getTitle())
                .bodySnapshot(content.getBody())
                .statusSnapshot(content.getStatus())
                .triggerType(triggerType)
                .editedBy(editedBy)
                .build());
        versionMediaService.snapshot(version, content.getId());
        return version;
    }

    private void publishChangedEvent(KnowledgeContent content, ContentChangedAction action) {
        ContentChangedEvent event = ContentChangedEvent.builder()
                .contentId(content.getId())
                .tenantId(content.getTenantId())
                .action(action)
                .finEnabled(content.isFinEnabled())
                .copilotEnabled(content.isCopilotEnabled())
                .build();
        try {
            outboxRepository.save(KnowledgeOutboxEvent.builder()
                    .tenantId(content.getTenantId())
                    .aggregateId(content.getId())
                    .eventType(action.name())
                    .payload(objectMapper.writeValueAsString(event))
                    .status(OutboxStatus.PENDING)
                    .build());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Không serialize được ContentChangedEvent", e);
        }
    }

    @Transactional
    public ContentResponse changeFolder(String tenantId, String id, String folderId) {
        KnowledgeContent content = requireContent(tenantId, id);
        content.setFolder(folderReference(folderId));
        return toEnrichedContentResponse(contentRepository.save(content));
    }

    private static final Set<String> SEARCH_SORT_WHITELIST = Set.of("updatedAt", "createdAt", "title", "publishedAt");
    /**
     * Upper bound on tags in one list filter; each costs a taxonomy-service call.
     */
    private static final int MAX_TAG_FILTERS = 20;

    @Transactional(readOnly = true)
    public PageResponse<ContentSummaryResponse> searchContent(String tenantId, String q, ContentType type,
            ContentStatus status, String folderId, String authorId, LocalDateTime dateFrom, LocalDateTime dateTo,
            Boolean finEnabled, Boolean copilotEnabled, Boolean helpcenterEnabled, String locale,
            ContentSource source, ContentSource sourceNot, ReviewStatus reviewStatus, String sourceId,
            ConnectorKind connectorKind, Boolean hasPendingChange, Boolean qualityFlagged, List<String> tagIds,
            int page,
            int size, String sort) {
        int pageSize = Math.min(size, 100);
        List<String> taggedIds = null;
        List<String> tagFilter = tagIds == null ? List.of()
                : tagIds.stream().filter(id -> id != null && !id.isBlank()).map(String::trim).distinct().toList();
        if (tagFilter.size() > MAX_TAG_FILTERS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "At most " + MAX_TAG_FILTERS + " tags can be filtered at once");
        }
        if (!tagFilter.isEmpty()) {
            taggedIds = knowledgeTagService.listContentIdsForTags(tenantId, tagFilter);
            if (taggedIds.isEmpty()) {
                return PageResponse.<ContentSummaryResponse>builder()
                        .items(List.of()).page(page).size(pageSize).totalElements(0).totalPages(0).build();
            }
        }
        Specification<KnowledgeContent> spec = buildSearchSpec(
                tenantId, q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, copilotEnabled,
                helpcenterEnabled, locale, source, sourceNot, reviewStatus, sourceId, connectorKind,
                hasPendingChange, qualityFlagged, taggedIds);
        Pageable pageable = PageRequest.of(page, pageSize, resolveSort(sort));
        Page<KnowledgeContent> result = contentRepository.findAll(spec, pageable);
        return PageResponse.<ContentSummaryResponse>builder()
                .items(toEnrichedSummaries(result.getContent()))
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();
    }

    private List<ContentSummaryResponse> toEnrichedSummaries(List<KnowledgeContent> contents) {
        Set<String> sourceIds = contents.stream()
                .map(KnowledgeContent::getSourceId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, ConnectorKind> connectorKindBySourceId = sourceRepository.findAllById(sourceIds).stream()
                .collect(Collectors.toMap(KnowledgeSource::getId, KnowledgeSource::getConnectorKind));

        return contents.stream()
                .map(content -> {
                    ContentSummaryResponse dto = mapper.toContentSummaryResponse(content);
                    dto.setConnectorKind(connectorKindBySourceId.get(content.getSourceId()));
                    return dto;
                })
                .toList();
    }

    private ContentResponse toEnrichedContentResponse(KnowledgeContent content) {
        ContentResponse response = mapper.toContentResponse(content);
        String sourceId = content.getSourceId();
        if (sourceId != null && !sourceId.isBlank()) {
            sourceRepository.findByIdAndTenantId(sourceId, content.getTenantId())
                    .map(KnowledgeSource::getConnectorKind)
                    .ifPresent(response::setConnectorKind);
        }
        return response;
    }

    private Specification<KnowledgeContent> buildSearchSpec(String tenantId, String q, ContentType type,
            ContentStatus status, String folderId, String authorId, LocalDateTime dateFrom, LocalDateTime dateTo,
            Boolean finEnabled, Boolean copilotEnabled, Boolean helpcenterEnabled, String locale,
            ContentSource source, ContentSource sourceNot, ReviewStatus reviewStatus, String sourceId,
            ConnectorKind connectorKind, Boolean hasPendingChange, Boolean qualityFlagged, List<String> ids) {
        Specification<KnowledgeContent> spec = (root, query, cb) -> cb.equal(root.get("tenantId"), tenantId);
        if (ids != null) {
            spec = spec.and((root, query, cb) -> root.get("id").in(ids));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("title")), like),
                    cb.like(cb.lower(root.get("body")), like)));
        }
        if (type != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), type));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (folderId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("folder").get("id"), folderId));
        }
        if (authorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("authorId"), authorId));
        }
        if (dateFrom != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), dateFrom));
        }
        if (dateTo != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), dateTo));
        }
        if (finEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("finEnabled"), finEnabled));
        }
        if (copilotEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("copilotEnabled"), copilotEnabled));
        }
        if (helpcenterEnabled != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("helpcenterEnabled"), helpcenterEnabled));
        }
        if (locale != null && !locale.isBlank()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("locale"), locale));
        }
        if (source != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("source"), source));
        }
        if (sourceNot != null) {
            spec = spec.and((root, query, cb) -> cb.notEqual(root.get("source"), sourceNot));
        }
        if (reviewStatus != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("reviewStatus"), reviewStatus));
        }
        if (sourceId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("sourceId"), sourceId));
        }
        if (connectorKind != null) {
            List<String> matchingSourceIds = sourceRepository.findByTenantIdAndConnectorKind(tenantId, connectorKind)
                    .stream().map(KnowledgeSource::getId).toList();
            spec = spec.and(matchingSourceIds.isEmpty()
                    ? (root, query, cb) -> cb.disjunction()
                    : (root, query, cb) -> root.get("sourceId").in(matchingSourceIds));
        }
        if (hasPendingChange != null) {
            spec = spec.and((root, query, cb) -> hasPendingChange
                    ? cb.isNotNull(root.get("pendingHash"))
                    : cb.isNull(root.get("pendingHash")));
        }
        if (qualityFlagged != null) {
            spec = spec.and((root, query, cb) -> qualityFlagged
                    ? cb.isNotNull(root.get("qualityFlag"))
                    : cb.isNull(root.get("qualityFlag")));
        }
        return spec;
    }

    private Sort resolveSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "updatedAt");
        }
        String[] parts = sortParam.split(",");
        String field = parts[0];
        if (!SEARCH_SORT_WHITELIST.contains(field)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort field: " + field);
        }
        Sort.Direction direction = (parts.length > 1 && "asc".equalsIgnoreCase(parts[1]))
                ? Sort.Direction.ASC : Sort.Direction.DESC;
        return Sort.by(direction, field);
    }

    @Transactional
    public ContentResponse createTranslation(String tenantId, String userId, String sourceId,
            CreateTranslationRequest request) {
        requireNotOverStorageQuota(tenantId);
        KnowledgeContent source = requireContent(tenantId, sourceId);
        String groupId = source.getTranslationGroupId();
        if (groupId == null) {
            groupId = source.getId();
            source.setTranslationGroupId(groupId);
            contentRepository.save(source);
        }
        KnowledgeContent translation = KnowledgeContent.builder()
                .tenantId(tenantId)
                .folder(source.getFolder())
                .type(source.getType())
                .title(request.getTitle())
                .body(request.getBody())
                .visibility(source.getVisibility())
                .authorityLevel(source.getAuthorityLevel())
                .finEnabled(source.isFinEnabled())
                .copilotEnabled(source.isCopilotEnabled())
                .helpcenterEnabled(source.isHelpcenterEnabled())
                .locale(request.getLocale())
                .translationGroupId(groupId)
                .ownerId(source.getOwnerId())
                .effectiveFrom(source.getEffectiveFrom())
                .effectiveTo(source.getEffectiveTo())
                .authorId(userId)
                .build();
        return toEnrichedContentResponse(contentRepository.save(translation));
    }

    @Transactional(readOnly = true)
    public List<ContentResponse> listTranslations(String tenantId, String contentId) {
        KnowledgeContent content = requireContent(tenantId, contentId);
        if (content.getTranslationGroupId() == null) {
            return List.of(toEnrichedContentResponse(content));
        }
        return contentRepository.findByTenantIdAndTranslationGroupId(tenantId, content.getTranslationGroupId())
                .stream().map(this::toEnrichedContentResponse).toList();
    }

    private KnowledgeContent requireContent(String tenantId, String id) {
        return contentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + id));
    }
}
