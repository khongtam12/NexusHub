package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.response.ChannelStatusResponse;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.conversationservice.mapper.ConversationMapper;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.ResponseEntity;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationBrandTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CONVERSATION_ID = "conversation-1";

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ContactServiceClient contactServiceClient;
    @Mock
    private ChannelClient channelClient;
    @Spy
    private ConversationMapper conversationMapper = new ConversationMapper();

    @InjectMocks
    private ConversationService conversationService;

    private ConversationDetailResponse detailOf(Conversation.ConversationBuilder builder) {
        Conversation conversation = builder.id(CONVERSATION_ID)
                .tenantId(TENANT_ID)
                .status(ConversationStatus.AGENT_HANDLED)
                .build();
        when(conversationRepository.findByIdAndTenantId(CONVERSATION_ID, TENANT_ID))
                .thenReturn(Optional.of(conversation));
        return conversationService.getConversationById(CONVERSATION_ID, TENANT_ID);
    }

    @Test
    void chatConversationTakesBrandFromItsChannel() {
        when(channelClient.getChannelStatus("channel-1")).thenReturn(ResponseEntity.ok(
                ChannelStatusResponse.builder().status("ACTIVE").canSend(true).brandId("brand-1").build()));

        ConversationDetailResponse response = detailOf(Conversation.builder()
                .channelType("TELEGRAM")
                .channelId("channel-1"));

        assertThat(response.getBrandId()).isEqualTo("brand-1");
    }

    @Test
    void emailConversationTakesBrandFromItsMailbox() {
        when(channelClient.getEmailChannelStatus(eq(TENANT_ID), eq("support@acme.test"), any()))
                .thenReturn(ResponseEntity.ok(EmailChannelStatusResponse.builder()
                        .status("ACTIVE").canSend(true).brandId("brand-2").build()));

        ConversationDetailResponse response = detailOf(Conversation.builder()
                .channelType("EMAIL")
                .emailMailbox("support@acme.test"));

        assertThat(response.getBrandId()).isEqualTo("brand-2");
    }

    @Test
    void channelFailureLeavesBrandEmpty() {
        when(channelClient.getChannelStatus("channel-1")).thenThrow(new IllegalStateException("channel down"));

        ConversationDetailResponse response = detailOf(Conversation.builder()
                .channelType("TELEGRAM")
                .channelId("channel-1"));

        assertThat(response.getBrandId()).isNull();
    }
}
