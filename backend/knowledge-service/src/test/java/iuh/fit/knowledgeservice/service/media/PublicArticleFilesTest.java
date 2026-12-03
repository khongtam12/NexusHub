package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersionMedia;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.KnowledgePdfStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PublicArticleFilesTest {

    private static final String TENANT = "tenant";
    private static final String ARTICLE = "article";
    private static final String PDF_ID = "11111111-1111-1111-1111-111111111111";
    private static final String DOCX_ID = "22222222-2222-2222-2222-222222222222";
    private static final String DRAFT_ID = "33333333-3333-3333-3333-333333333333";
    private static final String OTHER_ARTICLE_ID = "44444444-4444-4444-4444-444444444444";
    private static final String PREFIX = "knowledge-attachments/v2/tenant/article/";
    private static final String PDF_CONFIG = "{\"storageKey\":\"knowledges/pdf/tenant/guide.pdf\",\"sizeBytes\":2048}";

    private final PublicArticleAccess access = mock(PublicArticleAccess.class);
    private final KnowledgeContentVersionMediaRepository versionMedia = mock(KnowledgeContentVersionMediaRepository.class);
    private final KnowledgeSourceRepository sources = mock(KnowledgeSourceRepository.class);
    private final KnowledgePdfStorage pdfStorage = mock(KnowledgePdfStorage.class);
    private final StorageServiceClient storage = mock(StorageServiceClient.class);
    private final PublicArticleFiles files = new PublicArticleFiles(access, versionMedia, sources, pdfStorage, storage);

    private final KnowledgePdfReadResponse signed = new KnowledgePdfReadResponse("https://s3.test/file", Instant.now());

    @BeforeEach
    void configure() {
        ReflectionTestUtils.setField(files, "token", "internal-token");
    }

    private static String link(String name, String assetId) {
        return "[" + name + "](/api/v1/knowledge/contents/" + ARTICLE + "/attachments/" + assetId + ")";
    }

    private static KnowledgeContentVersionMedia row(String id, String key, String type, String name) {
        return KnowledgeContentVersionMedia.builder().sourceLocator(name)
                .asset(MediaAsset.builder().id(id).tenantId(TENANT).s3Key(key).contentType(type).byteSize(100).build())
                .build();
    }

    private void publishedArticle(KnowledgeContent content, String publishedBody, KnowledgeContentVersionMedia... rows) {
        var version = KnowledgeContentVersion.builder().id("v1").bodySnapshot(publishedBody).build();
        when(access.requirePublished(TENANT, ARTICLE))
                .thenReturn(new PublicArticleAccess.PublishedArticle(content, version));
        when(versionMedia.findByVersionIdOrderByDisplayOrderAsc("v1")).thenReturn(List.of(rows));
    }

    private void writtenArticleWithAttachments() {
        publishedArticle(KnowledgeContent.builder().id(ARTICLE).tenantId(TENANT).build(),
                "See " + link("guide.pdf", PDF_ID) + " and " + link("spec.docx", DOCX_ID),
                row(PDF_ID, PREFIX + "a".repeat(64), "application/pdf", "guide.pdf"),
                row(DOCX_ID, PREFIX + "b".repeat(64), "application/octet-stream", "spec.docx"),
                row(DRAFT_ID, PREFIX + "c".repeat(64), "application/pdf", "draft-only.pdf"));
    }

    @Test
    void describe_listsOnlyAttachmentsLinkedFromThePublishedText() {
        writtenArticleWithAttachments();

        var result = files.describe(TENANT, ARTICLE);

        assertThat(result.originalFile()).isNull();
        assertThat(result.attachments()).extracting("id", "fileName", "kind", "previewable").containsExactly(
                org.assertj.core.groups.Tuple.tuple(PDF_ID, "guide.pdf", "pdf", true),
                org.assertj.core.groups.Tuple.tuple(DOCX_ID, "spec.docx", "doc", false));
    }

    @Test
    void describe_ofAnArticleThatIsNotPublic_isEmptyRatherThanAnError() {
        when(access.requirePublished(TENANT, ARTICLE))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

        var result = files.describe(TENANT, ARTICLE);

        assertThat(result.originalFile()).isNull();
        assertThat(result.attachments()).isEmpty();
    }

    @Test
    void attachmentUrl_signsPublishedFileWithRequestedMode() {
        writtenArticleWithAttachments();
        when(storage.readKnowledgeAttachment(any(), any())).thenReturn(signed);

        assertThat(files.attachmentUrl(TENANT, ARTICLE, PDF_ID, PublicArticleFiles.Mode.VIEW)).isEqualTo(signed);

        verify(storage).readKnowledgeAttachment("internal-token", new StorageServiceClient.KnowledgeAttachmentReadRequest(
                TENANT, ARTICLE, PREFIX + "a".repeat(64), "guide.pdf", "application/pdf", "inline"));
    }

    @Test
    void attachmentUrl_refusesFilesOnlyInTheDraftOrFromAnotherArticle() {
        writtenArticleWithAttachments();

        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, DRAFT_ID, PublicArticleFiles.Mode.DOWNLOAD), 404);
        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, OTHER_ARTICLE_ID, PublicArticleFiles.Mode.DOWNLOAD),
                404);
        verifyNoInteractions(storage);
    }

    @Test
    void attachmentUrl_refusesAssetsOutsideTheArticleNamespaceOrBlockedNames() {
        publishedArticle(KnowledgeContent.builder().id(ARTICLE).tenantId(TENANT).build(),
                link("pic.png", PDF_ID) + link("run.exe", DOCX_ID),
                row(PDF_ID, "knowledge/tenant/" + "a".repeat(64) + ".png", "image/png", "pic.png"),
                row(DOCX_ID, PREFIX + "b".repeat(64), "application/octet-stream", "run.exe"));

        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, PDF_ID, PublicArticleFiles.Mode.DOWNLOAD), 404);
        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, DOCX_ID, PublicArticleFiles.Mode.DOWNLOAD), 404);
        assertThat(files.describe(TENANT, ARTICLE).attachments()).isEmpty();
    }

    @Test
    void attachmentUrl_viewingADownloadOnlyFile_isABadRequest() {
        writtenArticleWithAttachments();

        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, DOCX_ID, PublicArticleFiles.Mode.VIEW), 400);
        verifyNoInteractions(storage);
    }

    @Test
    void withoutPublishSnapshot_noAttachmentIsReachable() {
        when(access.requirePublished(TENANT, ARTICLE)).thenReturn(new PublicArticleAccess.PublishedArticle(
                KnowledgeContent.builder().id(ARTICLE).tenantId(TENANT).body(link("guide.pdf", PDF_ID)).build(), null));

        assertStatus(() -> files.attachmentUrl(TENANT, ARTICLE, PDF_ID, PublicArticleFiles.Mode.DOWNLOAD), 404);
        verifyNoInteractions(versionMedia, storage);
    }

    @Test
    void fileBasedArticle_describesAndSignsItsOriginalUpload() {
        var source = KnowledgeSource.builder().id("src").tenantId(TENANT).name("Quy trình")
                .connectorKind(ConnectorKind.PDF_UPLOAD).config(PDF_CONFIG).build();
        when(sources.findByIdAndTenantId("src", TENANT)).thenReturn(Optional.of(source));
        publishedArticle(KnowledgeContent.builder().id(ARTICLE).tenantId(TENANT).sourceId("src").build(), "## PDF page 1");
        when(pdfStorage.createReadUrl(TENANT, PDF_CONFIG, "attachment", "Quy trình.pdf")).thenReturn(signed);

        var original = files.describe(TENANT, ARTICLE).originalFile();

        assertThat(original).isNotNull();
        assertThat(original.fileName()).isEqualTo("Quy trình.pdf");
        assertThat(original.sizeBytes()).isEqualTo(2048L);
        assertThat(original.previewable()).isTrue();
        assertThat(files.originalFileUrl(TENANT, ARTICLE, PublicArticleFiles.Mode.DOWNLOAD)).isEqualTo(signed);
    }

    @Test
    void articleFromAWebsiteOrWithoutSource_hasNoOriginalFile() {
        var crawl = KnowledgeSource.builder().id("src").tenantId(TENANT)
                .connectorKind(ConnectorKind.WEBSITE_CRAWL).config("{}").build();
        when(sources.findByIdAndTenantId("src", TENANT)).thenReturn(Optional.of(crawl));
        publishedArticle(KnowledgeContent.builder().id(ARTICLE).tenantId(TENANT).sourceId("src").build(), "text");

        assertThat(files.describe(TENANT, ARTICLE).originalFile()).isNull();
        assertStatus(() -> files.originalFileUrl(TENANT, ARTICLE, PublicArticleFiles.Mode.VIEW), 404);
        verifyNoInteractions(pdfStorage);
    }

    @Test
    void modeParsing() {
        assertThat(PublicArticleFiles.Mode.parse(null)).isEqualTo(PublicArticleFiles.Mode.DOWNLOAD);
        assertThat(PublicArticleFiles.Mode.parse("VIEW")).isEqualTo(PublicArticleFiles.Mode.VIEW);
        assertStatus(() -> PublicArticleFiles.Mode.parse("inline"), 400);
    }

    private static void assertStatus(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, int status) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(status));
    }
}
