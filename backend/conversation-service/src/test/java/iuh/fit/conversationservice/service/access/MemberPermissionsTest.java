package iuh.fit.conversationservice.service.access;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MemberPermissionsTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static MemberPermissions member(String role, String json) throws Exception {
        return new MemberPermissions("member-1", role, MAPPER.readTree(json));
    }

    @Test
    void grantsAreCheckedPerModule() throws Exception {
        MemberPermissions member = member("CUSTOM",
                "{\"outbound\":{\"access\":\"SOME\",\"granted\":[\"outbound:export_data\"]},\"reports\":{\"access\":\"NONE\"}}");

        assertThat(member.allows("outbound", "outbound:export_data")).isTrue();
        assertThat(member.allows("outbound", "outbound:bulk_message")).isFalse();
        assertThat(member.allows("reports", "reports:access")).isFalse();
    }

    @Test
    void unconfiguredModuleFallsBackToRole() throws Exception {
        assertThat(member("ADMIN", "{}").allows("outbound", "outbound:export_data")).isTrue();
        assertThat(member("AGENT", "{}").allows("outbound", "outbound:export_data")).isFalse();
        assertThat(member("OWNER", "{\"outbound\":{\"access\":\"NONE\"}}").allows("outbound", "outbound:export_data")).isTrue();
    }

    @Test
    void fullAccessGrantsEveryKey() throws Exception {
        assertThat(member("CUSTOM", "{\"outbound\":{\"access\":\"ALL\"}}").allows("outbound", "outbound:bulk_message")).isTrue();
        assertThat(member("CUSTOM", "{\"outbound\":{\"access\":\"FULL\"}}").allows("outbound", "outbound:bulk_message")).isTrue();
    }
}
