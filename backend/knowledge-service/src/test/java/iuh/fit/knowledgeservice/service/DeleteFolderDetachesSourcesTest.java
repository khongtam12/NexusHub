package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateFolderRequest;
import iuh.fit.knowledgeservice.dto.response.DeleteFolderResponse;
import iuh.fit.knowledgeservice.dto.response.FolderResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * deleteFolder() truoc day khong he kiem tra KnowledgeSource dang tro toi folder
 * sap xoa -> de lai source.folder_id mo coi. Source khong "thuoc ve" folder
 * (folder chi la noi source do xep content dong bo ve), nen hanh vi dung la
 * *go lien ket* chu khong phai chan xoa hay xoa luon source.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({KnowledgeFolderService.class, KnowledgeMapperImpl.class})
class DeleteFolderDetachesSourcesTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private KnowledgeFolderService folderService;
    @Autowired
    private KnowledgeFolderRepository folderRepository;
    @Autowired
    private KnowledgeSourceRepository sourceRepository;
    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private KnowledgeContentService contentService;

    private FolderResponse createFolder(String name, String parentId) {
        CreateFolderRequest request = new CreateFolderRequest();
        request.setName(name);
        request.setParentId(parentId);
        return folderService.createFolder(TENANT, "user-1", request);
    }

    private KnowledgeSource persistSource(String name, String folderId) {
        KnowledgeFolder folder = folderId == null ? null : folderRepository.getReferenceById(folderId);
        return sourceRepository.save(KnowledgeSource.builder()
                .tenantId(TENANT)
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name(name)
                .config("{}")
                .folder(folder)
                .build());
    }

    private KnowledgeSource reload(String sourceId) {
        entityManager.flush();
        entityManager.clear();
        return sourceRepository.findById(sourceId).orElseThrow();
    }

    @Test
    void deletingAnEmptyFolder_detachesTheSourcesPointingAtIt() {
        FolderResponse folder = createFolder("guides", null);
        KnowledgeSource source = persistSource("docs", folder.getId());

        DeleteFolderResponse result = folderService.deleteFolder(TENANT, folder.getId(), false);

        assertEquals(1, result.getDetachedSourceCount());
        KnowledgeSource reloaded = reload(source.getId());
        assertNull(reloaded.getFolder(), "source phai duoc go lien ket, khong con tro toi folder da xoa");
        assertTrue(folderRepository.findById(folder.getId()).isEmpty());
    }

    @Test
    void deletingAFolder_doesNotDeleteTheSourceItself() {
        FolderResponse folder = createFolder("guides", null);
        KnowledgeSource source = persistSource("docs", folder.getId());

        folderService.deleteFolder(TENANT, folder.getId(), false);

        assertTrue(sourceRepository.findById(source.getId()).isPresent(),
                "xoa folder khong duoc xoa source -- source chi tro toi folder, khong thuoc ve no");
        assertEquals("docs", reload(source.getId()).getName());
    }

    @Test
    void cascadeDelete_detachesSourcesAcrossTheWholeSubtree() {
        FolderResponse root = createFolder("root", null);
        FolderResponse child = createFolder("child", root.getId());
        KnowledgeSource atRoot = persistSource("root-src", root.getId());
        KnowledgeSource atChild = persistSource("child-src", child.getId());

        DeleteFolderResponse result = folderService.deleteFolder(TENANT, root.getId(), true);

        assertEquals(2, result.getDeletedFolderCount());
        assertEquals(2, result.getDetachedSourceCount());
        assertNull(reload(atRoot.getId()).getFolder());
        assertNull(reload(atChild.getId()).getFolder());
    }

    @Test
    void deletingAFolder_leavesSourcesOfOtherFoldersAlone() {
        FolderResponse doomed = createFolder("doomed", null);
        FolderResponse kept = createFolder("kept", null);
        persistSource("doomed-src", doomed.getId());
        KnowledgeSource keptSource = persistSource("kept-src", kept.getId());

        folderService.deleteFolder(TENANT, doomed.getId(), false);

        assertEquals(kept.getId(), reload(keptSource.getId()).getFolder().getId());
    }

    @Test
    void deletingAFolderWithNoSources_reportsZeroDetached() {
        FolderResponse folder = createFolder("guides", null);

        assertEquals(0, folderService.deleteFolder(TENANT, folder.getId(), false).getDetachedSourceCount());
    }

    @Test
    void noDanglingFolderIdRemainsAfterAnyFolderDeletion() {
        FolderResponse folder = createFolder("guides", null);
        persistSource("a", folder.getId());
        persistSource("b", folder.getId());
        persistSource("c", null);

        folderService.deleteFolder(TENANT, folder.getId(), false);
        entityManager.flush();
        entityManager.clear();

        long dangling = sourceRepository.findByTenantId(TENANT).stream()
                .filter(s -> s.getFolder() != null)
                .filter(s -> folderRepository.findById(s.getFolder().getId()).isEmpty())
                .count();
        assertEquals(0, dangling, "khong duoc con source nao tro toi folder da bi xoa");
    }
}
