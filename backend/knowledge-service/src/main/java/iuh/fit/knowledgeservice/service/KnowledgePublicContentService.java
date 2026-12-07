package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class KnowledgePublicContentService {
    private static final String UNCATEGORIZED_KEY = "";
    static final int MIN_QUERY_LENGTH = 2;
    static final int MAX_QUERY_LENGTH = 100;
    static final int MAX_SEARCH_RESULTS = 50;
    private static final int SNIPPET_BEFORE = 60;
    private static final int SNIPPET_AFTER = 120;
    static final int POPULAR_LIMIT = 5;
    static final int POPULAR_WINDOW_DAYS = 30;
    static final int MAX_QUERY_WORDS = 8;
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeFolderRepository folderRepository;
    private final KnowledgeMapper mapper;
    private final HelpCenterSettingsService helpCenterSettingsService;
    private final TeammateDirectory teammateDirectory;
    private final HelpCenterArticleDailyViewsRepository dailyViewsRepository;

    public KnowledgePublicContentService(KnowledgeContentRepository contentRepository,
            KnowledgeFolderRepository folderRepository, KnowledgeMapper mapper,
            HelpCenterSettingsService helpCenterSettingsService, TeammateDirectory teammateDirectory,
            HelpCenterArticleDailyViewsRepository dailyViewsRepository) {
        this.contentRepository = contentRepository;
        this.folderRepository = folderRepository;
        this.mapper = mapper;
        this.helpCenterSettingsService = helpCenterSettingsService;
        this.teammateDirectory = teammateDirectory;
        this.dailyViewsRepository = dailyViewsRepository;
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
    public List<PublicContentResponse> searchPublicContent(String tenantId, String query) {
        String term = normalizeQuery(query);
        if (term.length() < MIN_QUERY_LENGTH) {
            return List.of();
        }
        // Words anywhere, ranked by relevance; the substring search still finds a term inside a longer
        // word (e.g. "word" in "password") when no whole word starts with it.
        String tsQuery = toPrefixTsQuery(term);
        List<KnowledgeContent> contents = tsQuery == null
                ? List.of()
                : contentRepository.fullTextSearchPublicHelpCenter(tenantId, tsQuery, MAX_SEARCH_RESULTS);
        if (contents.isEmpty()) {
            contents = contentRepository.searchPublicHelpCenter(
                    tenantId, "%" + escapeLike(term) + "%", PageRequest.of(0, MAX_SEARCH_RESULTS));
        }
        if (contents.isEmpty()) {
            return List.of();
        }
        Map<String, TeammateDirectory.Teammate> teammates = teammateDirectory.forTenant(tenantId);
        return contents.stream()
                .map(c -> {
                    PublicContentResponse response = withAuthor(mapper.toPublicContentSummaryResponse(c), c, teammates);
                    response.setSnippet(snippet(c.getBody(), term));
                    return response;
                })
                .toList();
    }

    static String normalizeQuery(String query) {
        if (query == null) {
            return "";
        }
        String term = TextFold.fold(query.trim().replaceAll("\\s+", " "));
        return term.length() > MAX_QUERY_LENGTH ? term.substring(0, MAX_QUERY_LENGTH) : term;
    }

    /** Words of the folded query, in order, without repeats. */
    static List<String> queryWords(String foldedTerm) {
        return NON_WORD.splitAsStream(foldedTerm)
                .filter(word -> !word.isEmpty())
                .distinct()
                .limit(MAX_QUERY_WORDS)
                .toList();
    }

    /**
     * Every word must match the start of a word in the article: {@code "reset pass"} becomes
     * {@code "reset:* & pass:*"}. Only letters and digits reach the query, so no tsquery syntax can be
     * injected. Returns null when the term has no word at all.
     */
    static String toPrefixTsQuery(String foldedTerm) {
        List<String> words = queryWords(foldedTerm);
        if (words.isEmpty()) {
            return null;
        }
        return words.stream().map(word -> word + ":*").collect(Collectors.joining(" & "));
    }

    static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    static String snippet(String markdownBody, String term) {
        if (markdownBody == null || markdownBody.isBlank()) {
            return null;
        }
        String text = markdownBody
                .replaceAll("```[a-zA-Z0-9_-]*", " ")
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("[#*_>`|~]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (text.isEmpty()) {
            return null;
        }
        int[] matched = foldedMatch(text, term);
        // Words found apart: centre the snippet on the longest one that occurs.
        if (matched == null) {
            matched = queryWords(term).stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .map(word -> foldedMatch(text, word))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        int start = matched == null ? 0 : Math.max(0, matched[0] - SNIPPET_BEFORE);
        int end = matched == null
                ? Math.min(text.length(), SNIPPET_BEFORE + SNIPPET_AFTER)
                : Math.min(text.length(), matched[1] + SNIPPET_AFTER);
        return (start > 0 ? "…" : "") + text.substring(start, end).trim() + (end < text.length() ? "…" : "");
    }

    private static int[] foldedMatch(String text, String term) {
        if (term.isEmpty()) {
            return null;
        }
        StringBuilder folded = new StringBuilder(text.length());
        List<Integer> origin = new ArrayList<>(text.length());
        for (int i = 0; i < text.length(); i++) {
            String part = TextFold.foldChar(text.charAt(i));
            for (int k = 0; k < part.length(); k++) {
                origin.add(i);
                folded.append(part.charAt(k));
            }
        }
        int hit = folded.indexOf(term);
        if (hit < 0) {
            return null;
        }
        return new int[]{origin.get(hit), origin.get(hit + term.length() - 1) + 1};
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
                    .description(folder.getDescription())
                    .icon(folder.getIcon())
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

    /**
     * The most viewed Help Center articles over the last {@value #POPULAR_WINDOW_DAYS} days. Views of articles
     * that are no longer public are ignored; articles nobody opened are not listed.
     */
    @Transactional(readOnly = true)
    public List<PublicContentResponse> listPopularContent(String tenantId) {
        Map<String, KnowledgeContent> contentsById = publicContents(tenantId).stream()
                .collect(Collectors.toMap(KnowledgeContent::getId, c -> c));
        if (contentsById.isEmpty()) {
            return List.of();
        }
        LocalDate since = LocalDate.now(ZoneOffset.UTC).minusDays(POPULAR_WINDOW_DAYS - 1L);
        return dailyViewsRepository.sumViewsByContent(tenantId, since).stream()
                .filter(v -> v.getViews() != null && v.getViews() > 0 && contentsById.containsKey(v.getContentId()))
                .sorted(Comparator.comparing(HelpCenterArticleDailyViewsRepository.ContentViewsProjection::getViews)
                        .reversed()
                        .thenComparing(v -> contentsById.get(v.getContentId()).getTitle()))
                .limit(POPULAR_LIMIT)
                .map(v -> mapper.toPublicContentSummaryResponse(contentsById.get(v.getContentId())))
                .toList();
    }

    private List<KnowledgeContent> publicContents(String tenantId) {
        return contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED);
    }
}
