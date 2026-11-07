package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.UnsubscribeInfoResponse;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CampaignUnsubscribeService {

    private final OutboundCampaignRecipientRepository recipientRepository;
    private final ContactServiceClient contactServiceClient;
    private final Clock clock;

    @Transactional(readOnly = true)
    public UnsubscribeInfoResponse info(String token) {
        OutboundCampaignRecipient recipient = require(token);
        return toResponse(recipient);
    }

    @Transactional
    public UnsubscribeInfoResponse unsubscribe(String token) {
        OutboundCampaignRecipient recipient = require(token);
        if (recipient.getUnsubscribedAt() == null) {
            contactServiceClient.unsubscribeContacts(recipient.getTenantId(),
                    Map.of("contactIds", List.of(recipient.getContactId())));
            recipient.setUnsubscribedAt(clock.instant());
            recipientRepository.save(recipient);
        }
        return toResponse(recipient);
    }

    private OutboundCampaignRecipient require(String token) {
        if (token == null || token.isBlank()) {
            throw new AppException(ErrorCode.CAMPAIGN_UNSUBSCRIBE_NOT_FOUND);
        }
        return recipientRepository.findByUnsubscribeToken(token)
                .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_UNSUBSCRIBE_NOT_FOUND));
    }

    private static UnsubscribeInfoResponse toResponse(OutboundCampaignRecipient recipient) {
        return UnsubscribeInfoResponse.builder()
                .maskedEmail(mask(recipient.getAddress()))
                .unsubscribed(recipient.getUnsubscribedAt() != null)
                .build();
    }

    static String mask(String email) {
        if (email == null || !email.contains("@")) {
            return "";
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        String visible = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return visible + "***" + email.substring(at);
    }
}
