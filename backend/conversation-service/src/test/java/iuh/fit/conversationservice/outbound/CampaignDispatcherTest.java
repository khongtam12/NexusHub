package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.client.MessageServiceClient;
import iuh.fit.conversationservice.dto.event.EmailOutboundEvent;
import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.service.CampaignContentRenderer;
import iuh.fit.conversationservice.outbound.service.CampaignConversationFactory;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import iuh.fit.conversationservice.outbound.service.EmailCampaignDispatcher;
import iuh.fit.conversationservice.outbound.service.TelegramCampaignDispatcher;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.service.EmailTemplateRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CampaignDispatcherTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final MessageServiceClient messageServiceClient = mock(MessageServiceClient.class);
    private final CampaignContentRenderer renderer =
            new CampaignContentRenderer(new EmailTemplateRenderer(), "https://app.test/");
    private final CampaignConversationFactory factory = new CampaignConversationFactory(conversationRepository);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private OutboundCampaign campaign;
    private OutboundCampaignRecipient recipient;

    @BeforeEach
    void setUp() {
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> {
            Conversation saved = inv.getArgument(0);
            saved.setId("conv-new");
            return saved;
        });
        campaign = OutboundCampaign.builder().id("camp-1").tenantId("t1").name("Black Friday")
                .channelId("ch-1").subject("Hello {{contact.name}}").body("<p>Hi {{contact.name}}</p>").build();
        recipient = OutboundCampaignRecipient.builder().id("r-1").contactId("contact-1").contactName("<An>")
                .address("an@mail.test").unsubscribeToken("tok").status(RecipientStatus.DISPATCHED).build();
    }

    @Test
    void emailCreatesClosedCampaignConversationAndQueuesNewThread() {
        campaign.setChannel(CampaignChannel.EMAIL);
        MailboxResponse mailbox = MailboxResponse.builder().id("mb-1").mailboxEmail("support@shop.test").build();
        EmailCampaignDispatcher dispatcher = new EmailCampaignDispatcher(factory, renderer, rabbitTemplate, clock);

        dispatcher.dispatch(campaign, recipient, new CampaignSenderValidator.Sender(null, mailbox));

        ArgumentCaptor<Conversation> conversation = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepository).save(conversation.capture());
        assertThat(conversation.getValue().getStatus()).isEqualTo(ConversationStatus.RESOLVED);
        assertThat(conversation.getValue().getOutboundCampaignId()).isEqualTo("camp-1");
        assertThat(conversation.getValue().getMailboxConnectionId()).isEqualTo("mb-1");
        assertThat(conversation.getValue().getAssignedAgentId()).isNull();

        ArgumentCaptor<EmailOutboundEvent> event = ArgumentCaptor.forClass(EmailOutboundEvent.class);
        verify(rabbitTemplate).convertAndSend(eq("email.outbound"), event.capture());
        assertThat(event.getValue().getConversationId()).isEqualTo("conv-new");
        assertThat(event.getValue().getInReplyTo()).isNull();
        assertThat(event.getValue().getTo()).containsExactly("an@mail.test");
        assertThat(event.getValue().getSenderId()).isEqualTo("system:campaign:camp-1");
        assertThat(event.getValue().getSubject()).isEqualTo("Hello <An>");
        assertThat(event.getValue().getHtmlBody()).contains("Hi &lt;An&gt;").contains("https://app.test/unsubscribe/tok");
        assertThat(recipient.getConversationId()).isEqualTo("conv-new");
    }

    @Test
    void telegramReusesOpenConversationAndSendsAsSystemSender() {
        campaign.setChannel(CampaignChannel.TELEGRAM);
        campaign.setBody("Chào {{contact.name}}");
        recipient.setAddress("111");
        Conversation open = Conversation.builder().id("conv-open").status(ConversationStatus.PENDING_AGENT).build();
        when(conversationRepository.findActiveConversationsByContactIdAndChannelTypeAndChannelId(
                "t1", "contact-1", "TELEGRAM", "ch-1")).thenReturn(List.of(open));
        TelegramCampaignDispatcher dispatcher = new TelegramCampaignDispatcher(conversationRepository, factory,
                renderer, messageServiceClient, clock);

        dispatcher.dispatch(campaign, recipient, new CampaignSenderValidator.Sender(null, null));

        verify(conversationRepository, never()).save(any(Conversation.class));
        ArgumentCaptor<OutboundMessageRequest> request = ArgumentCaptor.forClass(OutboundMessageRequest.class);
        verify(messageServiceClient).sendMessage(request.capture());
        assertThat(request.getValue().getConversationId()).isEqualTo("conv-open");
        assertThat(request.getValue().getSenderId()).isEqualTo("system:campaign:camp-1");
        assertThat(request.getValue().getSenderType()).isEqualTo("AGENT");
        assertThat(request.getValue().getContent()).isEqualTo("Chào <An>");
        assertThat(recipient.getStatus()).isEqualTo(RecipientStatus.SENT);
    }

    @Test
    void telegramCreatesClosedConversationWhenNoneIsOpenAndFailsOnEmptyText() {
        campaign.setChannel(CampaignChannel.TELEGRAM);
        campaign.setBody("{{contact.company}}");
        when(conversationRepository.findActiveConversationsByContactIdAndChannelTypeAndChannelId(
                any(), any(), any(), any())).thenReturn(List.of());
        TelegramCampaignDispatcher dispatcher = new TelegramCampaignDispatcher(conversationRepository, factory,
                renderer, messageServiceClient, clock);

        assertThatThrownBy(() -> dispatcher.dispatch(campaign, recipient, new CampaignSenderValidator.Sender(null, null)))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(messageServiceClient);
    }
}
