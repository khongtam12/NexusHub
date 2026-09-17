package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class KnowledgePublicContentService {
    private static final String UNCATEGORIZED_KEY = "";

    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeFolderRepository folderRepository;
    private final KnowledgeMapper mapper;
    private final HelpCenterSettingsService helpCenterSettingsService;
    private final TeammateDirectory teammateDirectory;

    public KnowledgePublicContentService(KnowledgeContentRepository contentRepository,
            KnowledgeFolderRepository folderRepository, KnowledgeMapper mapper,
            HelpCenterSettingsService helpCenterSettingsService, TeammateDirectory teammateDirectory) {
        this.contentRepository = contentRepository;
        this.folderRepository = folderRepository;
        this.mapper = mapper;
        this.helpCenterSettingsService = helpCenterSettingsService;
        this.teammateDirectory = teammateDirectory;
    }

    @Transactional(readOnly = true)
    public List<PublicContentResponse> listPublicContent(String tenantId) {
        List<KnowledgeContent> contents = publicContents(tenantId);
        Map<String, TeammateDirectory.Teammate> teammates = teammateDirectory.forTenant(tenantId);
        return contents.stream()
                .map(c -> withAuthor(mapper.toPublicContentSummaryResponse(c), c, teammates))
                .toList();
    }

    @Transactional(readOnly = true)
    public PublicContentResponse getPublicContent(String tenantId, String id) {
        KnowledgeContent content = contentRepository
                .findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                        id, tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + id));
        return withAuthor(mapper.toPublicContentResponse(content), content,
                teammateDirectory.forTenant(tenantId));
    }

    private PublicContentResponse withAuthor(PublicContentResponse response, KnowledgeContent content,
            Map<String, TeammateDirectory.Teammate> teammates) {
        TeammateDirectory.Teammate author = content.getAuthorId() == null
                ? null
                : teammates.get(content.getAuthorId());
        if (author != null) {
            response.setAuthorName(author.name());
            response.setAuthorAvatarUrl(author.avatarUrl());
        }
        return response;
    }

    @Transactional(readOnly = true)
    public PublicHelpCenterSettingsResponse getPublicSettings(String tenantId) {
        return helpCenterSettingsService.getForPublic(tenantId);
    }

    @Transactional(readOnly = true)
    public List<HelpCenterCategoryResponse> listPublicCategories(String tenantId) {
        List<KnowledgeContent> contents = publicContents(tenantId);

        Map<String, Long> countsByFolderKey = contents.stream()
                .collect(Collectors.groupingBy(
                        c -> c.getFolder() == null ? UNCATEGORIZED_KEY : c.getFolder().getId(),
                        Collectors.counting()));

        Set<String> folderIds = countsByFolderKey.keySet().stream()
                .filter(key -> !key.equals(UNCATEGORIZED_KEY))
                .collect(Collectors.toSet());

        Map<String, KnowledgeFolder> foldersById = folderIds.isEmpty()
                ? Map.of()
                : folderRepository.findByTenantIdAndIdIn(tenantId, folderIds).stream()
                        .collect(Collectors.toMap(KnowledgeFolder::getId, f -> f));

        List<KnowledgeFolder> orderedFolders = new ArrayList<>(foldersById.values());
        orderedFolders.sort(Comparator.comparing(KnowledgeFolder::getSortOrder).thenComparing(KnowledgeFolder::getName));

        Map<String, TeammateDirectory.Teammate> teammates = orderedFolders.isEmpty()
                ? Map.of()
                : teammateDirectory.forTenant(tenantId);

        List<HelpCenterCategoryResponse> result = new ArrayList<>();
        long uncategorizedCount = countsByFolderKey.getOrDefault(UNCATEGORIZED_KEY, 0L);
        for (KnowledgeFolder folder : orderedFolders) {
            Long count = countsByFolderKey.get(folder.getId());
            if (count == null) {
                continue;
            }
            TeammateDirectory.Teammate owner = folder.getCreatedBy() == null
                    ? null
                    : teammates.get(folder.getCreatedBy());
            result.add(HelpCenterCategoryResponse.builder()
                    .folderId(folder.getId())
                    .name(folder.getName())
                    .articleCount(count.intValue())
                    .ownerName(owner == null ? null : owner.name())
                    .ownerAvatarUrl(owner == null ? null : owner.avatarUrl())
                    .build());
        }

        for (String folderId : folderIds) {
            if (!foldersById.containsKey(folderId)) {
                uncategorizedCount += countsByFolderKey.get(folderId);
            }
        }

        if (uncategorizedCount > 0) {
            result.add(HelpCenterCategoryResponse.builder()
                    .folderId(null)
                    .name("Uncategorized")
                    .articleCount((int) uncategorizedCount)
                    .build());
        }

        return result;
    }

    private List<KnowledgeContent> publicContents(String tenantId) {
        return contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED);
    }
}
