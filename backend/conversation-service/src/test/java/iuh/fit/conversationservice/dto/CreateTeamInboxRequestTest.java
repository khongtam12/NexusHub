package iuh.fit.conversationservice.dto;

import iuh.fit.conversationservice.dto.request.CreateTeamInboxRequest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class CreateTeamInboxRequestTest {

    @Test
    void acceptsRequestWithoutOfficeHoursAndReplyTime() {
        String json = """
                {"userId":"user-1","tenantId":"tenant-1","name":"Support","ignoreAwayStatus":false,
                "maxAssignmentLimit":0,"isDefault":false,"memberIds":[],"channelIds":[]}
                """;

        CreateTeamInboxRequest request = JsonMapper.builder().build().readValue(json, CreateTeamInboxRequest.class);

        assertThat(request.getName()).isEqualTo("Support");
        assertThat(request.getOfficeHoursEnabled()).isNull();
        assertThat(request.getReplyTimeEnabled()).isNull();
    }
}
