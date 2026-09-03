package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;

public interface SourceConnector {

    ConnectorKind kind();

    String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception;

    default void applyOutcome(SourceSyncRunService.RunCounters counters, SourceContentUpserter.PageOutcome outcome) {
        switch (outcome) {
            case CREATED -> counters.created++;
            case UPDATED -> counters.updated++;
            case SKIPPED_UNCHANGED -> counters.unchanged++;
            case SKIPPED_ALREADY_PUBLISHED -> {
                counters.skipped++;
                counters.changedButSkipped++;
            }
        }
    }
}
