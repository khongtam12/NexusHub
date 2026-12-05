package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.SourceSyncRun;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SourceSyncRunSkipReasonsTest {

    @Test
    void skip_countsTotalAndPerReason() {
        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        counters.skip("LOGIN_REQUIRED");
        counters.skip("LOGIN_REQUIRED");
        counters.skip("ROBOTS_DISALLOWED", 3);
        counters.skip("FILTERED", 0);

        assertThat(counters.skipped).isEqualTo(5);
        assertThat(counters.skipReasons).containsExactly(
                Map.entry("LOGIN_REQUIRED", 2), Map.entry("ROBOTS_DISALLOWED", 3));
    }

    @Test
    void applyTo_storesSkipReasonsAsJsonThatRoundTrips() {
        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        counters.skip("THIN_CONTENT");
        counters.flagged = 2;
        SourceSyncRun run = new SourceSyncRun();

        counters.applyTo(run);

        assertThat(run.getPagesFlagged()).isEqualTo(2);
        assertThat(SourceSyncRunService.readSkipReasons(run.getSkipReasons()))
                .containsExactly(Map.entry("THIN_CONTENT", 1));
    }

    @Test
    void noReasons_storeNullAndReadEmpty() {
        assertThat(SourceSyncRunService.writeSkipReasons(Map.of())).isNull();
        assertThat(SourceSyncRunService.readSkipReasons(null)).isEmpty();
        assertThat(SourceSyncRunService.readSkipReasons("not json")).isEmpty();
    }
}
