package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.client.WorkspaceEntitlementsClient;
import iuh.fit.conversationservice.dto.event.EmailOutboundEvent;
import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class EmailCampaignDispatcher implements CampaignChannelDispatcher {

    static final String EMAIL_OUTBOUND_QUEUE = "email.outbound";

    private final CampaignConversationFactory conversationFactory;
    private final CampaignContentRenderer renderer;
    private final RabbitTemplate rabbitTemplate;
    private final WorkspaceEntitlementsClient workspaceEntitlementsClient;
    private final Clock clock;

    public EmailCampaignDispatcher(CampaignConversationFactory conversationFactory,
            CampaignContentRenderer renderer,
            RabbitTemplate rabbitTemplate,
            Clock clock) {
        this(conversationFactory, renderer, rabbitTemplate, null, clock);
    }

    @Autowired
    public EmailCampaignDispatcher(CampaignConversationFactory conversationFactory,
            CampaignContentRenderer renderer,
            RabbitTemplate rabbitTemplate,
            WorkspaceEntitlementsClient workspaceEntitlementsClient,
            Clock clock) {
        this.conversationFactory = conversationFactory;
        this.renderer = renderer;
        this.rabbitTemplate = rabbitTemplate;
        this.workspaceEntitlementsClient = workspaceEntitlementsClient;
        this.clock = clock;
    }

    @Override
    public CampaignChannel channel() {
        return CampaignChannel.EMAIL;
    }

    @Override
    public void dispatch(OutboundCampaign campaign, OutboundCampaignRecipient recipient,
            CampaignSenderValidator.Sender sender) {
        MailboxResponse mailbox = sender.mailbox();
        boolean showAttribution = resolveShowAttribution(campaign.getTenantId());
        CampaignContentRenderer.EmailContent content =
                renderer.renderEmail(campaign.getSubject(), campaign.getBody(), recipient, showAttribution);
        Conversation conversation = conversationFactory.createClosed(campaign, recipient, content.text(),
                new CampaignConversationFactory.EmailFields(content.subject(), mailbox.getMailboxEmail(), mailbox.getId()));

        EmailOutboundEvent event = buildEvent(campaign.getTenantId(), conversation.getId(), campaign.senderId(),
                mailbox, recipient.getAddress(), content);
        publishAfterCommit(event);

        recipient.setConversationId(conversation.getId());
        recipient.setStatus(RecipientStatus.DISPATCHED);
        recipient.setDispatchedAt(clock.instant());
    }

    public void sendTest(String tenantId, String senderId, MailboxResponse mailbox, String to,
            CampaignContentRenderer.EmailContent content) {
        rabbitTemplate.convertAndSend(EMAIL_OUTBOUND_QUEUE, buildEvent(tenantId, null, senderId, mailbox, to, content));
    }

    private boolean resolveShowAttribution(String tenantId) {
        try {
            Map<String, Object> settings = workspaceEntitlementsClient.getWorkspaceSettings(tenantId);
            if (settings != null && settings.get("showAttribution") instanceof Boolean flag) {
                return flag;
            }
        } catch (Exception ignored) {
        }
        return true;
    }

    private static EmailOutboundEvent buildEvent(String tenantId, String conversationId, String senderId,
            MailboxResponse mailbox, String to, CampaignContentRenderer.EmailContent content) {
        return EmailOutboundEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .tenantId(tenantId)
                .conversationId(conversationId)
                .senderId(senderId)
                .mailboxConnectionId(mailbox.getId())
                .mailboxEmail(mailbox.getMailboxEmail())
                .to(List.of(to))
                .subject(content.subject())
                .textBody(content.text())
                .htmlBody(content.html())
                .build();
    }

    private void publishAfterCommit(EmailOutboundEvent event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    rabbitTemplate.convertAndSend(EMAIL_OUTBOUND_QUEUE, event);
                }
            });
            return;
        }
        rabbitTemplate.convertAndSend(EMAIL_OUTBOUND_QUEUE, event);
    }
}
