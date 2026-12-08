package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.HelpCenterArticleDailyViews;
import iuh.fit.knowledgeservice.model.HelpCenterArticleFeedback;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MediaUploader;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Case 3+4 -- KnowledgeContentVersion.contentId va ContentMedia.contentId tro
 * toi KnowledgeContent. Assert qua hop dong cua service/DTO (khong doi truoc va
 * sau khi chuyen sang @ManyToOne).
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({KnowledgeContentService.class, KnowledgeMapperImpl.class, MediaMirrorService.class, MediaLimits.class})
class ContentChildrenLinkTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private KnowledgeContentService contentService;
    @Autowired
    private MediaMirrorService mediaMirrorService;
    @Autowired
    private KnowledgeContentVersionRepository versionRepository;
    @Autowired
    private ContentMediaRepository contentMediaRepository;
    @Autowired
    private MediaAssetRepository assetRepository;
    @Autowired
    private HelpCenterArticleDailyViewsRepository helpCenterViewsRepository;
    @Autowired
    private HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository;

    @MockitoBean
    private SafeHttpFetcher fetcher;
    @MockitoBean
    private MediaUploader uploader;
    @MockitoBean
    private StorageServiceClient storageServiceClient;
    @MockitoBean
    private ContentVersionMediaService versionMediaService;
    @MockitoBean
    private KnowledgeTagService knowledgeTagService;

    private ContentResponse createContent(String title) {
        return contentService.createContent(TENANT, "user-1", CreateContentRequest.builder()
                .type(ContentType.PUBLIC_ARTICLE)
                .title(title)
                .body("body of " + title)
                .authorityLevel(AuthorityLevel.FAQ)
                .build());
    }

    private MediaAsset persistAsset(String sha256) {
        return assetRepository.save(MediaAsset.builder()
                .tenantId(TENANT)
                .sha256(sha256)
                .s3Key("knowledge/" + TENANT + "/" + sha256)
                .publicUrl("https://cdn.example.com/" + sha256)
                .contentType("image/png")
                .byteSize(10L)
                .createdAt(LocalDateTime.now())
                .build());
    }

    // ---------- Case 3: KnowledgeContentVersion.contentId ----------

    @Test
    void publishContent_writesAVersionBoundToThatContent() {
        ContentResponse content = createContent("guide");

        contentService.publishContent(TENANT, content.getId(), "user-1");

        List<ContentVersionResponse> versions = contentService.listVersions(TENANT, content.getId());
        assertEquals(1, versions.size());
        assertEquals(content.getId(), versions.get(0).getContentId());
        assertEquals("guide", versions.get(0).getTitleSnapshot());
    }

    @Test
    void listVersions_onlyReturnsVersionsOfTheRequestedContent() {
        ContentResponse first = createContent("guide");
        ContentResponse second = createContent("faq");
        contentService.publishContent(TENANT, first.getId(), "user-1");
        contentService.publishContent(TENANT, second.getId(), "user-1");

        assertEquals(1, contentService.listVersions(TENANT, first.getId()).size());
        assertEquals(first.getId(), contentService.listVersions(TENANT, first.getId()).get(0).getContentId());
    }

    @Test
    void restoreVersion_restoresTheSnapshotAndRecordsANewVersion() {
        ContentResponse content = createContent("guide");
        contentService.publishContent(TENANT, content.getId(), "user-1");
        String versionId = contentService.listVersions(TENANT, content.getId()).get(0).getId();

        ContentResponse restored = contentService.restoreVersion(TENANT, content.getId(), versionId, "user-2");

        assertEquals("guide", restored.getTitle());
        assertEquals(2, contentService.listVersions(TENANT, content.getId()).size());
    }

    @Test
    void deleteContent_alsoRemovesItsVersions() {
        ContentResponse content = createContent("guide");
        ContentResponse other = createContent("faq");
        contentService.publishContent(TENANT, content.getId(), "user-1");
        contentService.publishContent(TENANT, other.getId(), "user-1");

        contentService.deleteContent(TENANT, content.getId());

        assertTrue(versionRepository.findByContentIdOrderByCreatedAtDesc(content.getId()).isEmpty());
        assertEquals(1, versionRepository.findByContentIdOrderByCreatedAtDesc(other.getId()).size());
    }

    @Test
    void deleteContent_alsoRemovesItsHelpCenterStats() {
        ContentResponse content = createContent("guide");
        ContentResponse other = createContent("faq");
        for (ContentResponse c : List.of(content, other)) {
            helpCenterViewsRepository.save(HelpCenterArticleDailyViews.builder()
                    .tenantId(TENANT).contentId(c.getId()).statDate(LocalDate.of(2026, 11, 1)).viewCount(3L).build());
            helpCenterFeedbackRepository.save(HelpCenterArticleFeedback.builder()
                    .tenantId(TENANT).contentId(c.getId()).visitorId("visitor-1").helpful(false)
                    .createdAt(LocalDateTime.now()).updatedAt(LocalDateTime.now()).build());
        }

        contentService.deleteContent(TENANT, content.getId());

        assertEquals(List.of(other.getId()), helpCenterViewsRepository.findAll().stream()
                .map(HelpCenterArticleDailyViews::getContentId).toList());
        assertEquals(List.of(other.getId()), helpCenterFeedbackRepository.findAll().stream()
                .map(HelpCenterArticleFeedback::getContentId).toList());
    }

    // ---------- Case 4: ContentMedia.contentId ----------

    @Test
    void linkAssets_createsOneRowPerAsset() {
        ContentResponse content = createContent("guide");
        MediaAsset first = persistAsset("aaa");
        MediaAsset second = persistAsset("bbb");

        mediaMirrorService.linkAssets(content.getId(), List.of(first.getId(), second.getId()));

        assertEquals(2, contentMediaRepository.findByContentId(content.getId()).size());
    }

    @Test
    void linkAssets_isIdempotent() {
        ContentResponse content = createContent("guide");
        MediaAsset asset = persistAsset("aaa");

        mediaMirrorService.linkAssets(content.getId(), List.of(asset.getId()));
        mediaMirrorService.linkAssets(content.getId(), List.of(asset.getId()));

        assertEquals(1, contentMediaRepository.findByContentId(content.getId()).size());
    }

    @Test
    void unlinkContentMedia_dropsTheLinksAndTheNowUnusedAsset() {
        ContentResponse content = createContent("guide");
        MediaAsset asset = persistAsset("aaa");
        mediaMirrorService.linkAssets(content.getId(), List.of(asset.getId()));

        mediaMirrorService.unlinkContentMedia(content.getId());

        assertTrue(contentMediaRepository.findByContentId(content.getId()).isEmpty());
        assertFalse(assetRepository.findById(asset.getId()).isPresent());
    }

    @Test
    void unlinkContentMedia_keepsAnAssetThatAnotherContentStillUses() {
        ContentResponse first = createContent("guide");
        ContentResponse second = createContent("faq");
        MediaAsset shared = persistAsset("aaa");
        mediaMirrorService.linkAssets(first.getId(), List.of(shared.getId()));
        mediaMirrorService.linkAssets(second.getId(), List.of(shared.getId()));

        mediaMirrorService.unlinkContentMedia(first.getId());

        assertTrue(contentMediaRepository.findByContentId(first.getId()).isEmpty());
        assertEquals(1, contentMediaRepository.findByContentId(second.getId()).size());
        assertTrue(assetRepository.findById(shared.getId()).isPresent(),
                "asset dung chung khong duoc xoa khi con content khac tro toi");
    }

    @Test
    void deleteContent_alsoRemovesItsMediaLinks() {
        ContentResponse content = createContent("guide");
        MediaAsset asset = persistAsset("aaa");
        mediaMirrorService.linkAssets(content.getId(), List.of(asset.getId()));

        contentService.deleteContent(TENANT, content.getId());

        assertTrue(contentMediaRepository.findByContentId(content.getId()).isEmpty());
    }
}
