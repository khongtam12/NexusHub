package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.connector.SourceConnector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SourceSyncRunnerOutcomeTest {

    @Mock
    private SourceSyncRunService runService;
    @Mock
    private KnowledgeSourceRepository sourceRepository;
    @Mock
    private SourceConnector connector;

    private static SourceSyncRunService.RunCounters counters(int found, int created, int failed) {
        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        counters.found = found;
        counters.created = created;
        counters.failed = failed;
        return counters;
    }

    @Test
    void classify_everyPageSkipped_isFailed() {
        SourceSyncRunService.RunCounters counters = counters(3, 0, 0);
        counters.skip("LOGIN_REQUIRED", 3);

        assertThat(SourceSyncRunner.classify(counters)).isEqualTo(SourceSyncRunStatus.FAILED);
    }

    @Test
    void classify_discoverySkippedEverything_isFailed() {
        SourceSyncRunService.RunCounters counters = counters(0, 0, 0);
        counters.skip("ROBOTS_DISALLOWED", 5);

        assertThat(SourceSyncRunner.classify(counters)).isEqualTo(SourceSyncRunStatus.FAILED);
    }

    @Test
    void classify_keptPages_succeedOrArePartial() {
        SourceSyncRunService.RunCounters ok = counters(3, 1, 0);
        ok.skip("THIN_CONTENT", 2);
        SourceSyncRunService.RunCounters partial = counters(3, 1, 1);
        SourceSyncRunService.RunCounters unchanged = counters(2, 0, 0);
        unchanged.unchanged = 2;
        SourceSyncRunService.RunCounters awaitingReview = counters(1, 0, 0);
        awaitingReview.changedButSkipped = 1;

        assertThat(SourceSyncRunner.classify(ok)).isEqualTo(SourceSyncRunStatus.SUCCEEDED);
        assertThat(SourceSyncRunner.classify(partial)).isEqualTo(SourceSyncRunStatus.PARTIAL);
        assertThat(SourceSyncRunner.classify(unchanged)).isEqualTo(SourceSyncRunStatus.SUCCEEDED);
        assertThat(SourceSyncRunner.classify(awaitingReview)).isEqualTo(SourceSyncRunStatus.SUCCEEDED);
    }

    @Test
    void fromSkips_picksMostCommonReason_andYieldsToErrors() {
        Map<String, Integer> reasons = new LinkedHashMap<>();
        reasons.put("THIN_CONTENT", 1);
        reasons.put("JS_REQUIRED", 4);

        assertThat(SyncFailureReason.fromSkips(reasons, 0)).contains(SyncFailureReason.JS_REQUIRED);
        assertThat(SyncFailureReason.fromSkips(reasons, 5)).isEmpty();
        assertThat(SyncFailureReason.fromSkips(Map.of(), 0)).isEmpty();
        assertThat(SyncFailureReason.forReason("DUPLICATE")).isEqualTo(SyncFailureReason.NO_USEFUL_CONTENT);
        assertThat(SyncFailureReason.forReason("BOT_CHALLENGE")).isEqualTo(SyncFailureReason.BLOCKED);
    }

    @Test
    void run_whereEveryPageHitASignInWall_failsWithSpecificReason() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("s1").tenantId("t1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL).build();
        when(connector.kind()).thenReturn(ConnectorKind.WEBSITE_CRAWL);
        when(runService.claim("run-1")).thenReturn(true);
        when(sourceRepository.findByIdAndTenantId("s1", "t1")).thenReturn(Optional.of(source));
        when(connector.sync(eq("run-1"), eq("t1"), eq("u1"), eq(source), any())).thenAnswer(invocation -> {
            SourceSyncRunService.RunCounters counters = invocation.getArgument(4);
            counters.found = 1;
            counters.skip("LOGIN_REQUIRED");
            return null;
        });

        new SourceSyncRunner(runService, sourceRepository, List.of(connector)).run("run-1", "t1", "s1", "u1");

        verify(runService).finish(eq("run-1"), any(), eq(SourceSyncRunStatus.FAILED), anyString(),
                eq(SyncFailureReason.LOGIN_REQUIRED));
        ArgumentCaptor<KnowledgeSource> saved = ArgumentCaptor.forClass(KnowledgeSource.class);
        verify(sourceRepository).save(saved.capture());
        assertThat(saved.getValue().getSyncStatus()).isEqualTo(SourceSyncStatus.BROKEN);
        assertThat(saved.getValue().getPublicErrorCode()).isEqualTo("CRAWL_LOGIN_REQUIRED");
    }

    @Test
    void run_withKeptPages_finishesWithoutSpecificReason() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("s1").tenantId("t1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL).build();
        when(connector.kind()).thenReturn(ConnectorKind.WEBSITE_CRAWL);
        when(runService.claim("run-1")).thenReturn(true);
        when(sourceRepository.findByIdAndTenantId("s1", "t1")).thenReturn(Optional.of(source));
        when(connector.sync(eq("run-1"), eq("t1"), eq("u1"), eq(source), any())).thenAnswer(invocation -> {
            SourceSyncRunService.RunCounters counters = invocation.getArgument(4);
            counters.found = 2;
            counters.created = 1;
            counters.skip("THIN_CONTENT");
            return null;
        });

        new SourceSyncRunner(runService, sourceRepository, List.of(connector)).run("run-1", "t1", "s1", "u1");

        verify(runService).finish(eq("run-1"), any(), eq(SourceSyncRunStatus.SUCCEEDED), isNull(), isNull());
    }
}
