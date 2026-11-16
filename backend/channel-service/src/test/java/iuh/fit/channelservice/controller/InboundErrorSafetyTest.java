package iuh.fit.channelservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.channelservice.dto.response.FacebookConnectionResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.response.InboundOutboxAdminResponse;
import iuh.fit.channelservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.channelservice.model.ChannelInboundOutbox;
import org.junit.jupiter.api.Test;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InboundErrorSafetyTest {
    @Test
    void connectionResponsesDoNotExposeStoredDiagnostic() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        var facebook = FacebookConnectionResponse.builder().lastInboundErrorMessage("SQLSTATE secret host").build();
        var telegram = TelegramConnectionResponse.builder().lastInboundErrorMessage("SQLSTATE secret host").build();
        assertThat(mapper.writeValueAsString(facebook)).contains("could not process").doesNotContain("SQLSTATE", "secret host");
        assertThat(mapper.writeValueAsString(telegram)).contains("could not process").doesNotContain("SQLSTATE", "secret host");
    }

    @Test
    void outboxResponseDoesNotExposeStoredDiagnostic() {
        var event = ChannelInboundOutbox.builder().lastError("SQLSTATE secret host").build();
        var response = InboundOutboxAdminResponse.from(event);
        assertThat(response.lastError()).contains("could not be delivered").doesNotContain("SQLSTATE", "secret");
        assertThat(event.getLastError()).isEqualTo("SQLSTATE secret host");
    }

    @Test
    void emailVerificationOnlyExposesTicketSettingsWithoutMutatingConfig() throws Exception {
        var config = Map.<String, Object>of("convertToTickets", true, "defaultTicketType", "type-1",
                "password", "secret-password", "lastInboundError", "SQLSTATE secret-host");
        var response = EmailChannelVerificationResponse.builder().valid(true).config(config).build();
        assertThat(response.getConfig()).containsOnlyKeys("convertToTickets", "defaultTicketType")
                .containsEntry("convertToTickets", true).containsEntry("defaultTicketType", "type-1");
        assertThat(new ObjectMapper().writeValueAsString(response))
                .doesNotContain("secret-password", "SQLSTATE", "secret-host");
        assertThat(config).containsEntry("password", "secret-password");
    }
}
