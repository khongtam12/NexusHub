package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.SourceSyncRunResponse;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Case 2 -- SourceSyncRun.sourceId tro toi KnowledgeSource.
 * Assert qua SourceSyncRunResponse.sourceId (hop dong khong doi truoc/sau khi
 * chuyen sang @ManyToOne).
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SourceSyncRunService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SourceSyncRunServiceLinkTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private SourceSyncRunService runService;
    @Autowired
    private SourceSyncRunRepository runRepository;
    @Autowired
    private KnowledgeSourceRepository sourceRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        runRepository.deleteAll();
        sourceRepository.deleteAll();
    }

    private KnowledgeSource persistSource(String name) {
        return sourceRepository.save(KnowledgeSource.builder()
                .tenantId(TENANT)
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name(name)
                .config("{}")
                .build());
    }

    private void finishAs(String runId, SourceSyncRunStatus status) {
        runService.finish(runId, new SourceSyncRunService.RunCounters(), status, null);
    }

    @Test
    void createPendingRun_linksTheRunToItsSource() {
        KnowledgeSource source = persistSource("docs");

        String runId = runService.createPendingRun(TENANT, source.getId(), "user-1");

        SourceSyncRunResponse run = runService.getRun(TENANT, runId);
        assertEquals(source.getId(), run.getSourceId());
        assertEquals(SourceSyncRunStatus.PENDING, run.getStatus());
    }

    @Test
    void hasActiveRun_isTrueOnlyWhilePendingOrRunning() {
        KnowledgeSource source = persistSource("docs");
        String runId = runService.createPendingRun(TENANT, source.getId(), "user-1");

        assertTrue(runService.hasActiveRun(source.getId()));

        finishAs(runId, SourceSyncRunStatus.SUCCEEDED);
        assertFalse(runService.hasActiveRun(source.getId()));
    }

    @Test
    void hasActiveRun_isScopedToItsOwnSource() {
        KnowledgeSource first = persistSource("docs");
        KnowledgeSource second = persistSource("faq");
        runService.createPendingRun(TENANT, first.getId(), "user-1");

        assertTrue(runService.hasActiveRun(first.getId()));
        assertFalse(runService.hasActiveRun(second.getId()));
    }

    @Test
    void hasConsecutiveFailures_countsOnlyTheMostRecentRunsOfThatSource() {
        KnowledgeSource source = persistSource("docs");
        finishAs(runService.createPendingRun(TENANT, source.getId(), "user-1"), SourceSyncRunStatus.FAILED);
        finishAs(runService.createPendingRun(TENANT, source.getId(), "user-1"), SourceSyncRunStatus.FAILED);

        assertTrue(runService.hasConsecutiveFailures(source.getId(), 2));

        finishAs(runService.createPendingRun(TENANT, source.getId(), "user-1"), SourceSyncRunStatus.SUCCEEDED);
        assertFalse(runService.hasConsecutiveFailures(source.getId(), 2));
    }

    @Test
    void listRuns_returnsOnlyRunsOfThatSourceNewestFirst() {
        KnowledgeSource source = persistSource("docs");
        KnowledgeSource other = persistSource("faq");
        runService.createPendingRun(TENANT, source.getId(), "user-1");
        runService.createPendingRun(TENANT, source.getId(), "user-2");
        runService.createPendingRun(TENANT, other.getId(), "user-3");

        List<SourceSyncRunResponse> runs = runService.listRuns(TENANT, source.getId(), 10);

        assertEquals(2, runs.size());
        assertTrue(runs.stream().allMatch(r -> r.getSourceId().equals(source.getId())));
    }

    @Test
    void listRuns_hidesRunsOwnedByAnotherTenant() {
        KnowledgeSource source = persistSource("docs");
        runService.createPendingRun("tenant-other", source.getId(), "user-1");

        assertTrue(runService.listRuns(TENANT, source.getId(), 10).isEmpty());
    }

    @Test
    void getRun_rejectsAnUnknownRunId() {
        assertThrows(ResponseStatusException.class, () -> runService.getRun(TENANT, "nope"));
    }

    @Test
    void deleteBySourceId_removesEveryRunOfThatSourceOnly() {
        KnowledgeSource source = persistSource("docs");
        KnowledgeSource other = persistSource("faq");
        runService.createPendingRun(TENANT, source.getId(), "user-1");
        runService.createPendingRun(TENANT, other.getId(), "user-2");

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> runRepository.deleteBySourceId(source.getId()));

        assertTrue(runService.listRuns(TENANT, source.getId(), 10).isEmpty());
        assertEquals(1, runService.listRuns(TENANT, other.getId(), 10).size());
    }
}
