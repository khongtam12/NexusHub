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

// Epic 5.2 (Help Center) -- knowledge-feature-plan-v0.1.md Epic 5. Tách
// riêng khỏi KnowledgeContentService (không phải thêm method vào đó) để
// KHÔNG ai vô tình gọi nhầm 1 method "list" chung rồi lộ draft/internal
// content ra public. Mọi query ở đây PHẢI đi qua
// findBy...TypeAndStatusAndHelpcenterEnabledTrue, không có đường tắt nào
// khác chạm KnowledgeContentRepository.
//
// Help Center admin (rut gon) -- knowledge-helpcenter-admin-plan-v0.1.md §4
// P3 mo rong them settings/categories, van giu dung nguyen tac tren.
@Service
public class KnowledgePublicContentService {
    // Sentinel cho nhom content khong co folderId -- khong dung null lam key
    // truc tiep trong map trung gian de tranh nham lan voi "khong tim thay".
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
        // Tra tên MỘT LẦN cho cả tenant rồi dùng chung -- không gọi
        // membership-service trong vòng lặp từng bài (D28).
        Map<String, TeammateDirectory.Teammate> teammates = teammateDirectory.forTenant(tenantId);
        // D36 -- nhánh danh sách KHÔNG trả body (xem KnowledgeMapper).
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

    // D26/D28 -- gắn TÊN tác giả (không phải authorId) vào DTO public. Tra
    // không ra thì để null, không rơi về id rút gọn: trang này ai cũng xem
    // được, mảnh id nội bộ không có lý do gì để ra ngoài.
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

    // D6 -- KHONG duoc goi getOrCreateForAdmin() o day: endpoint public nhan
    // tenantId tu do tu URL (khong xac thuc), tao row o day se cho phep bat
    // ky ai bom rac vao DB bang UUID ngau nhien.
    @Transactional(readOnly = true)
    public PublicHelpCenterSettingsResponse getPublicSettings(String tenantId) {
        return helpCenterSettingsService.getForPublic(tenantId);
    }

    // D1/D2/D3/D4 -- gom content public theo folder truc tiep (khong de quy
    // folder con), sap theo sortOrder/name cua folder, nhom "Uncategorized"
    // (folderId null HOAC folder da bi xoa) luon o cuoi.
    @Transactional(readOnly = true)
    public List<HelpCenterCategoryResponse> listPublicCategories(String tenantId) {
        List<KnowledgeContent> contents = publicContents(tenantId);

        Map<String, Long> countsByFolderKey = contents.stream()
                .collect(Collectors.groupingBy(
                        c -> c.getFolderId() == null ? UNCATEGORIZED_KEY : c.getFolderId(),
                        Collectors.counting()));

        Set<String> folderIds = countsByFolderKey.keySet().stream()
                .filter(key -> !key.equals(UNCATEGORIZED_KEY))
                .collect(Collectors.toSet());

        // Loc them tenantId (khong chi IN id) -- chan ro ri ten folder cheo
        // tenant neu mot folderId tren content bi lech du lieu o dau do.
        Map<String, KnowledgeFolder> foldersById = folderIds.isEmpty()
                ? Map.of()
                : folderRepository.findByTenantIdAndIdIn(tenantId, folderIds).stream()
                        .collect(Collectors.toMap(KnowledgeFolder::getId, f -> f));

        List<KnowledgeFolder> orderedFolders = new ArrayList<>(foldersById.values());
        orderedFolders.sort(Comparator.comparing(KnowledgeFolder::getSortOrder).thenComparing(KnowledgeFolder::getName));

        // D26 -- byline "By <tên>" trên thẻ category, quy đổi từ createdBy.
        // Chỉ gọi khi thật sự có folder để tra: tenant chưa có category nào
        // thì không đụng tới membership-service.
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

        // Folder co id tren content nhung khong tra duoc entity (da bi xoa) --
        // gom vao Uncategorized thay vi lam sap ca trang public.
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
