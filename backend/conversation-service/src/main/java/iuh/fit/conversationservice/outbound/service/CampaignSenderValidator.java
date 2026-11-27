package iuh.fit.conversationservice.outbound.service;

import feign.FeignException;
import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.NotificationClient;
import iuh.fit.conversationservice.dto.response.ChannelStatusResponse;
import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.ChannelDetail;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class CampaignSenderValidator {

    private static final Set<String> SENDABLE_MAIL_PROVIDERS = Set.of("IMAP", "SMTP");

    private final ChannelClient channelClient;
    private final NotificationClient notificationClient;

    public record Sender(ChannelDetail channel, MailboxResponse mailbox) {
    }

    public ChannelDetail requireChannel(String tenantId, String channelId, CampaignChannel channel) {
        if (channelId == null || channelId.isBlank() || channel == null) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_CHANNEL);
        }
        ChannelDetail detail;
        try {
            detail = channelClient.getChannel(tenantId, channelId);
        } catch (FeignException ex) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_CHANNEL);
        }
        if (detail == null || !tenantId.equals(detail.getTenantId())
                || !channel.name().equals(detail.getChannelType())) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_CHANNEL);
        }
        return detail;
    }

    public Sender requireSendable(String tenantId, String channelId, CampaignChannel channel) {
        ChannelDetail detail = requireChannel(tenantId, channelId, channel);
        if (!Boolean.TRUE.equals(detail.getIsActive())) {
            throw new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
        }
        if (channel == CampaignChannel.TELEGRAM) {
            ChannelStatusResponse status = channelStatus(channelId);
            if (status == null || !Boolean.TRUE.equals(status.getCanSend())) {
                throw new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
            }
            return new Sender(detail, null);
        }
        String mailboxEmail = detail.mailboxEmail();
        if (mailboxEmail == null) {
            throw new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
        }
        MailboxResponse mailbox;
        try {
            mailbox = notificationClient.getMailboxConnections(tenantId, channelId, mailboxEmail);
        } catch (FeignException ex) {
            throw new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
        }
        if (mailbox == null
                || !"CONNECTED".equalsIgnoreCase(mailbox.getStatus())
                || !Boolean.TRUE.equals(mailbox.getChannelActive())
                || mailbox.getProvider() == null
                || !SENDABLE_MAIL_PROVIDERS.contains(mailbox.getProvider().trim().toUpperCase())) {
            throw new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE);
        }
        return new Sender(detail, mailbox);
    }

    private ChannelStatusResponse channelStatus(String channelId) {
        try {
            return channelClient.getChannelStatus(channelId).getBody();
        } catch (FeignException ex) {
            return null;
        }
    }
}
