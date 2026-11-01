package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import iuh.fit.conversationservice.dto.response.ContactResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.Conversation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationDetailFieldsTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    @Test
    void readsCompanyNameFromContactServicePayload() throws JsonProcessingException {
        ContactResponse contact = objectMapper.readValue(
                "{\"id\":\"c1\",\"companyId\":\"co1\",\"companyName\":\"Acme\"}", ContactResponse.class);

        assertThat(contact.getCompanyName()).isEqualTo("Acme");
    }

    @Test
    void detailResponseExposesEmailSubject() {
        Conversation conversation = Conversation.builder()
                .id("conv-1")
                .emailSubject("Refund request")
                .build();

        ConversationDetailResponse response = new ConversationMapper().toConversationDetailResponse(conversation);

        assertThat(response.getEmailSubject()).isEqualTo("Refund request");
    }
}
