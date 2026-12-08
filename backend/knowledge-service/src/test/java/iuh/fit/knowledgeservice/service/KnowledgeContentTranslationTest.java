package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.request.CreateTranslationRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * createTranslation()/listTranslations() truoc day khong co test nao. Trong dot
 * chuyen FK sang @ManyToOne, mot lenh sua hang loat da sua nham dong 499 cua
 * KnowledgeContentService (bien `source` o day la KnowledgeContent -- ban goc de
 * dich -- chu khong phai KnowledgeSource); chi compiler bat duoc. Bo test nay
 * chot lai hanh vi de lan sau co luoi an toan that.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({KnowledgeContentService.class, KnowledgeMapperImpl.class})
class KnowledgeContentTranslationTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private KnowledgeContentService contentService;
    @Autowired
    private KnowledgeContentRepository contentRepository;
    @Autowired
    private KnowledgeFolderRepository folderRepository;

    @MockitoBean
    private MediaMirrorService mediaMirrorService;
    @MockitoBean
    private ContentVersionMediaService versionMediaService;
    @MockitoBean
    private KnowledgeTagService knowledgeTagService;

    private ContentResponse createContent(String title, String folderId) {
        return contentService.createContent(TENANT, "author-1", CreateContentRequest.builder()
                .type(ContentType.INTERNAL_ARTICLE)
                .title(title)
                .body("body of " + title)
                .authorityLevel(AuthorityLevel.PRODUCT_DOC)
                .folderId(folderId)
                .locale("vi")
                .build());
    }

    private ContentResponse translate(String sourceId, String locale, String title) {
        return contentService.createTranslation(TENANT, "translator-1", sourceId,
                CreateTranslationRequest.builder().locale(locale).title(title).body("noi dung " + locale).build());
    }

    private String persistFolder() {
        return folderRepository.save(KnowledgeFolder.builder()
                .tenantId(TENANT).name("guides").createdBy("user-1").build()).getId();
    }

    /**
     * Chot dong 499: ban dich phai thua folderId cua content GOC. Neu ai do lai
     * nham `source` sang KnowledgeSource va lay folder cua source, test nay do.
     */
    @Test
    void translation_inheritsTheFolderOfTheSourceContent() {
        String folderId = persistFolder();
        ContentResponse original = createContent("Getting started", folderId);

        ContentResponse translation = translate(original.getId(), "en", "Getting started (EN)");

        assertEquals(folderId, translation.getFolderId());
        assertEquals(folderId, contentRepository.findById(translation.getId()).orElseThrow().getFolder().getId());
    }

    @Test
    void translation_ofAContentWithNoFolder_hasNoFolderEither() {
        ContentResponse original = createContent("Unfiled", null);

        assertNull(translate(original.getId(), "en", "Unfiled (EN)").getFolderId());
    }

    @Test
    void firstTranslation_stampsTheSourceAsTheTranslationGroup() {
        ContentResponse original = createContent("Getting started", null);
        assertNull(original.getTranslationGroupId());

        ContentResponse translation = translate(original.getId(), "en", "Getting started (EN)");

        assertEquals(original.getId(), translation.getTranslationGroupId());
        assertEquals(original.getId(),
                contentRepository.findById(original.getId()).orElseThrow().getTranslationGroupId());
    }

    @Test
    void furtherTranslations_joinTheSameGroup() {
        ContentResponse original = createContent("Getting started", null);
        ContentResponse en = translate(original.getId(), "en", "EN");
        ContentResponse ja = translate(original.getId(), "ja", "JA");

        assertEquals(original.getId(), en.getTranslationGroupId());
        assertEquals(original.getId(), ja.getTranslationGroupId());
    }

    @Test
    void translation_copiesTheSourceMetadataButTakesItsOwnLocaleTitleAndAuthor() {
        ContentResponse original = createContent("Getting started", null);

        ContentResponse translation = translate(original.getId(), "en", "Getting started (EN)");

        assertEquals(original.getType(), translation.getType());
        assertEquals(original.getVisibility(), translation.getVisibility());
        assertEquals(original.getAuthorityLevel(), translation.getAuthorityLevel());
        assertEquals("en", translation.getLocale());
        assertEquals("Getting started (EN)", translation.getTitle());
        assertEquals("noi dung en", translation.getBody());
        assertNotNull(translation.getId());
        assertTrue(!translation.getId().equals(original.getId()));
    }

    @Test
    void listTranslations_returnsTheWholeGroupFromEitherSide() {
        ContentResponse original = createContent("Getting started", null);
        ContentResponse en = translate(original.getId(), "en", "EN");

        assertEquals(2, contentService.listTranslations(TENANT, original.getId()).size());
        assertEquals(2, contentService.listTranslations(TENANT, en.getId()).size());
    }

    @Test
    void listTranslations_ofAContentWithNoGroup_returnsJustItself() {
        ContentResponse lonely = createContent("Lonely", null);

        List<ContentResponse> found = contentService.listTranslations(TENANT, lonely.getId());

        assertEquals(1, found.size());
        assertEquals(lonely.getId(), found.get(0).getId());
    }

    @Test
    void createTranslation_rejectsAnUnknownOrForeignTenantSource() {
        ContentResponse original = createContent("Getting started", null);

        assertThrows(ResponseStatusException.class, () -> translate("nope", "en", "EN"));
        assertThrows(ResponseStatusException.class, () -> contentService.createTranslation(
                "other-tenant", "u", original.getId(),
                CreateTranslationRequest.builder().locale("en").title("EN").body("b").build()));
    }
}
