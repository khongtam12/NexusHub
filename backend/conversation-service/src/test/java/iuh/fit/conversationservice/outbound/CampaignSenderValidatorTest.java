package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.NotificationClient;
import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.ChannelDetail;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CampaignSenderValidatorTest {

    private final ChannelClient channelClient = mock(ChannelClient.class);
    private final NotificationClient notificationClient = mock(NotificationClient.class);
    private final CampaignSenderValidator validator = new CampaignSenderValidator(channelClient, notificationClient);

    private void emailChannel(String tenant, boolean active) {
        when(channelClient.getChannel("t1", "ch")).thenReturn(ChannelDetail.builder().id("ch").tenantId(tenant)
                .channelType("EMAIL").isActive(active).config(Map.of("mailboxEmail", "support@shop.test")).build());
    }

    private MailboxResponse mailbox(String provider, String status) {
        MailboxResponse mailbox = new MailboxResponse();
        mailbox.setId("mb-1");
        mailbox.setMailboxEmail("support@shop.test");
        mailbox.setProvider(provider);
        mailbox.setStatus(status);
        mailbox.setChannelActive(true);
        return mailbox;
    }

    @Test
    void acceptsConnectedImapMailbox() {
        emailChannel("t1", true);
        when(notificationClient.getMailboxConnections("t1", "ch", "support@shop.test"))
                .thenReturn(mailbox("IMAP", "CONNECTED"));

        CampaignSenderValidator.Sender sender = validator.requireSendable("t1", "ch", CampaignChannel.EMAIL);

        assertThat(sender.mailbox().getId()).isEqualTo("mb-1");
    }

    @Test
    void rejectsGmailMailboxBecauseOutboundIsDisabled() {
        emailChannel("t1", true);
        when(notificationClient.getMailboxConnections("t1", "ch", "support@shop.test"))
                .thenReturn(mailbox("GMAIL", "CONNECTED"));

        assertThatThrownBy(() -> validator.requireSendable("t1", "ch", CampaignChannel.EMAIL))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
    }

    @Test
    void rejectsChannelOfAnotherTenantOrWrongType() {
        emailChannel("t2", true);
        assertThatThrownBy(() -> validator.requireChannel("t1", "ch", CampaignChannel.EMAIL))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_CHANNEL);

        emailChannel("t1", true);
        assertThatThrownBy(() -> validator.requireChannel("t1", "ch", CampaignChannel.TELEGRAM))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_CHANNEL);
    }

    @Test
    void rejectsInactiveChannel() {
        emailChannel("t1", false);
        assertThatThrownBy(() -> validator.requireSendable("t1", "ch", CampaignChannel.EMAIL))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
    }
}
