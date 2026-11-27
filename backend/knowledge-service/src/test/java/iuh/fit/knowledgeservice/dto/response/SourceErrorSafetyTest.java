package iuh.fit.knowledgeservice.dto.response;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SourceErrorSafetyTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void legacySourceErrorDoesNotExposeDiagnostics() throws Exception {
        SourceResponse source = SourceResponse.builder().lastError("SQLSTATE: secret query").build();
        String json = mapper.writeValueAsString(source);
        assertThat(json).contains("could not be synchronized").doesNotContain("SQLSTATE", "secret query");
    }

    @Test
    void legacyRunErrorDoesNotExposeDiagnostics() throws Exception {
        SourceSyncRunResponse run = SourceSyncRunResponse.builder().lastError("database host secret").build();
        String json = mapper.writeValueAsString(run);
        assertThat(json).contains("could not be synchronized").doesNotContain("database host secret");
    }
}
