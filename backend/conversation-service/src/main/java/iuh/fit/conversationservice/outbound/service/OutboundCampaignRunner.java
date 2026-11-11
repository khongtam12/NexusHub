package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class OutboundCampaignRunner {

    private static final int MAX_ERROR_LENGTH = 500;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OutboundCampaignRepository campaignRepository;
    private final OutboundCampaignRecipientRepository recipientRepository;
    private final CampaignAudienceResolver audienceResolver;
    private final CampaignSenderValidator senderValidator;
    private final Map<CampaignChannel, CampaignChannelDispatcher> dispatchers = new EnumMap<>(CampaignChannel.class);
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int emailPerTick;
    private final int telegramPerTick;

    public OutboundCampaignRunner(OutboundCampaignRepository campaignRepository,
            OutboundCampaignRecipientRepository recipientRepository,
            CampaignAudienceResolver audienceResolver,
            CampaignSenderValidator senderValidator,
            List<CampaignChannelDispatcher> dispatcherList,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${app.outbound.email.per-tick:10}") int emailPerTick,
            @Value("${app.outbound.telegram.per-tick:20}") int telegramPerTick) {
        this.campaignRepository = campaignRepository;
        this.recipientRepository = recipientRepository;
        this.audienceResolver = audienceResolver;
        this.senderValidator = senderValidator;
        dispatcherList.forEach(dispatcher -> dispatchers.put(dispatcher.channel(), dispatcher));
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.emailPerTick = emailPerTick;
        this.telegramPerTick = telegramPerTick;
    }

    public boolean claim(String campaignId) {
        Integer updated = tx.execute(status -> campaignRepository.claimDue(campaignId, clock.instant()));
        return updated != null && updated == 1;
    }

    public void processTick(String campaignId) {
        OutboundCampaign campaign = campaignRepository.findById(campaignId).orElse(null);
        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return;
        }
        if (!recipientRepository.existsByCampaign_Id(campaignId)) {
            try {
                snapshotRecipients(campaign);
            } catch (AppException ex) {
                fail(campaignId, ex.getErrorCode().getMessage());
                return;
            } catch (RuntimeException ex) {
                log.warn("Chưa lấy được danh sách người nhận của chiến dịch {}: {}", campaignId, ex.getMessage());
                return;
            }
        }

        CampaignSenderValidator.Sender sender;
        try {
            sender = senderValidator.requireSendable(campaign.getTenantId(), campaign.getChannelId(),
                    campaign.getChannel());
        } catch (AppException ex) {
            fail(campaignId, ex.getErrorCode().getMessage());
            return;
        }

        int batch = campaign.getChannel() == CampaignChannel.EMAIL ? emailPerTick : telegramPerTick;
        List<String> pendingIds = recipientRepository.findPendingIds(campaignId, PageRequest.of(0, batch));
        if (pendingIds.isEmpty()) {
            finish(campaignId);
            return;
        }
        for (String recipientId : pendingIds) {
            if (!dispatchOne(campaignId, recipientId, sender)) {
                return;
            }
        }
    }

    private void snapshotRecipients(OutboundCampaign campaign) {
        CampaignAudienceResolver.Audience audience = audienceResolver.resolve(campaign.getTenantId(),
                campaign.getChannel(), campaign.getChannelId(), campaign.getSegmentId());
        tx.executeWithoutResult(status -> {
            OutboundCampaign managed = campaignRepository.findById(campaign.getId()).orElseThrow();
            List<OutboundCampaignRecipient> recipients = audience.candidates().stream()
                    .map(candidate -> OutboundCampaignRecipient.builder()
                            .campaign(managed)
                            .tenantId(managed.getTenantId())
                            .contactId(candidate.contactId())
                            .contactName(candidate.name())
                            .contactCompany(candidate.company())
                            .address(candidate.address())
                            .status(candidate.eligible() ? RecipientStatus.PENDING : RecipientStatus.SKIPPED)
                            .skipReason(candidate.skipReason())
                            .unsubscribeToken(candidate.eligible() && managed.getChannel() == CampaignChannel.EMAIL
                                    ? newToken() : null)
                            .build())
                    .toList();
            recipientRepository.saveAll(recipients);
        });
    }

    private boolean dispatchOne(String campaignId, String recipientId, CampaignSenderValidator.Sender sender) {
        try {
            Boolean proceed = tx.execute(status -> {
                OutboundCampaign campaign = campaignRepository.findById(campaignId).orElse(null);
                if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
                    return false;
                }
                if (recipientRepository.claimPending(recipientId, clock.instant()) != 1) {
                    return true;
                }
                OutboundCampaign current = campaignRepository.findById(campaignId).orElseThrow();
                OutboundCampaignRecipient recipient = recipientRepository.findById(recipientId).orElseThrow();
                dispatchers.get(current.getChannel()).dispatch(current, recipient, sender);
                recipientRepository.save(recipient);
                return true;
            });
            return Boolean.TRUE.equals(proceed);
        } catch (RuntimeException ex) {
            log.warn("Gửi chiến dịch {} cho người nhận {} thất bại: {}", campaignId, recipientId, ex.getMessage());
            markFailed(recipientId, ex.getMessage());
            return true;
        }
    }

    private void markFailed(String recipientId, String error) {
        tx.executeWithoutResult(status -> recipientRepository.findById(recipientId).ifPresent(recipient -> {
            recipient.setStatus(RecipientStatus.FAILED);
            recipient.setError(truncate(error));
            recipientRepository.save(recipient);
        }));
    }

    private void finish(String campaignId) {
        tx.executeWithoutResult(status -> campaignRepository.findById(campaignId).ifPresent(campaign -> {
            if (campaign.getStatus() != CampaignStatus.SENDING) {
                return;
            }
            Instant now = clock.instant();
            campaign.setStatus(CampaignStatus.SENT);
            campaign.setFinishedAt(now);
            campaign.setUpdatedAt(now);
        }));
    }

    private void fail(String campaignId, String reason) {
        tx.executeWithoutResult(status -> campaignRepository.findById(campaignId).ifPresent(campaign -> {
            if (campaign.getStatus() != CampaignStatus.SENDING) {
                return;
            }
            Instant now = clock.instant();
            campaign.setStatus(CampaignStatus.FAILED);
            campaign.setFailureReason(truncate(reason));
            campaign.setFinishedAt(now);
            campaign.setUpdatedAt(now);
        }));
    }

    private static String newToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
