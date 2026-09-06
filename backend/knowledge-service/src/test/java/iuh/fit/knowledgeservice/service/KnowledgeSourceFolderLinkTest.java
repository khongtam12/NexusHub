package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Case 1 -- KnowledgeSource.folderId tro toi KnowledgeFolder.
 * Test viet theo hop dong cua SourceResponse.folderId (khong doi truoc/sau khi
 * chuyen sang @ManyToOne) de dung lam moc so sanh cho ca hai phia.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({KnowledgeSourceService.class, KnowledgeMapperImpl.class})
class KnowledgeSourceFolderLinkTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private KnowledgeSourceService sourceService;
    @Autowired
    private KnowledgeFolderRepository folderRepository;
    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private KnowledgeContentService contentService;
    @MockitoBean
    private StorageServiceClient storageServiceClient;
    @MockitoBean
    private SourceSyncRunService runService;
    @MockitoBean
    private SourceSyncRunner syncRunner;

    private KnowledgeFolder persistFolder(String name) {
        return folderRepository.save(KnowledgeFolder.builder()
                .tenantId(TENANT)
                .name(name)
                .createdBy("user-1")
                .build());
    }

    private SourceResponse reload(String sourceId) {
        return sourceService.listSources(TENANT).stream()
                .filter(s -> s.getId().equals(sourceId))
                .findFirst()
                .orElseThrow();
    }

    private SourceResponse createSource(String folderId) {
        return sourceService.createSource(TENANT, CreateSourceRequest.builder()
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name("docs site")
                .config("{\"rootUrl\":\"https://example.com\"}")
                .contentType(ContentType.PUBLIC_ARTICLE)
                .folderId(folderId)
                .build());
    }

    @Test
    void createSource_withFolder_keepsTheFolderIdOnTheResponse() {
        KnowledgeFolder folder = persistFolder("guides");

        SourceResponse created = createSource(folder.getId());

        assertEquals(folder.getId(), created.getFolderId());
    }

    @Test
    void createSource_withoutFolder_leavesFolderIdNull() {
        assertNull(createSource(null).getFolderId());
    }

    @Test
    void createSource_persistsTheFolderLinkSoItSurvivesAReload() {
        KnowledgeFolder folder = persistFolder("guides");
        String sourceId = createSource(folder.getId()).getId();

        assertEquals(folder.getId(), reload(sourceId).getFolderId());
    }

    @Test
    void updateSource_movesTheSourceToAnotherFolder() {
        KnowledgeFolder first = persistFolder("guides");
        KnowledgeFolder second = persistFolder("faq");
        String sourceId = createSource(first.getId()).getId();

        SourceResponse updated = sourceService.updateSource(TENANT, sourceId,
                UpdateSourceRequest.builder().folderId(second.getId()).build());

        assertEquals(second.getId(), updated.getFolderId());
    }

    @Test
    void updateSource_clearFolder_detachesTheSourceFromItsFolder() {
        KnowledgeFolder folder = persistFolder("guides");
        String sourceId = createSource(folder.getId()).getId();

        SourceResponse updated = sourceService.updateSource(TENANT, sourceId,
                UpdateSourceRequest.builder().clearFolder(true).build());

        assertNull(updated.getFolderId());
        assertNull(reload(sourceId).getFolderId());
    }

    @Test
    void updateSource_withoutFolderFields_leavesTheExistingFolderUntouched() {
        KnowledgeFolder folder = persistFolder("guides");
        String sourceId = createSource(folder.getId()).getId();

        SourceResponse updated = sourceService.updateSource(TENANT, sourceId,
                UpdateSourceRequest.builder().name("renamed").build());

        assertEquals("renamed", updated.getName());
        assertEquals(folder.getId(), updated.getFolderId());
    }

    @Test
    void deletingTheFolderRowLeavesTheSourceReadableWithADanglingFolderId() {
        KnowledgeFolder folder = persistFolder("guides");
        String sourceId = createSource(folder.getId()).getId();
        String folderId = folder.getId();

        // Mo phong dung production: folder bi xoa o mot transaction khac, luc do
        // source khong nam trong persistence context.
        entityManager.flush();
        entityManager.clear();
        folderRepository.deleteById(folderId);
        entityManager.flush();
        entityManager.clear();

        // Khong co FK constraint (ConstraintMode.NO_CONSTRAINT) -- hanh vi nay
        // giu nguyen nhu truoc khi chuyen sang @ManyToOne: source van doc duoc,
        // folder_id van tro toi mot hang da bi xoa.
        assertEquals(folderId, reload(sourceId).getFolderId());
    }
}
