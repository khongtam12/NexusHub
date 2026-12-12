package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class OutboundCampaignRunner {

    private static final int MAX_ERROR_LENGTH = 500;
    private static final String DELIVERY_FAILED = "DELIVERY_FAILED";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OutboundCampaignRepository campaignRepository;
    private final OutboundCampaignRecipientRepository recipientRepository;
    private final ConversationRepository conversationRepository;
    private final CampaignAudienceResolver audienceResolver;
    private final CampaignSenderValidator senderValidator;
    private final Map<CampaignChannel, CampaignChannelDispatcher> dispatchers = new EnumMap<>(CampaignChannel.class);
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int emailPerTick;
    private final int telegramPerTick;
    private final Duration snapshotTimeout;
    private final PlanEntitlementGuard planEntitlementGuard;

    public OutboundCampaignRunner(OutboundCampaignRepository campaignRepository,
            OutboundCampaignRecipientRepository recipientRepository,
            ConversationRepository conversationRepository,
            CampaignAudienceResolver audienceResolver,
            CampaignSenderValidator senderValidator,
            List<CampaignChannelDispatcher> dispatcherList,
            PlatformTransactionManager transactionManager,
            Clock clock,
            int emailPerTick,
            int telegramPerTick,
            long snapshotTimeoutMinutes) {
        this(campaignRepository, recipientRepository, conversationRepository, audienceResolver,
                senderValidator, dispatcherList, transactionManager, clock, emailPerTick,
                telegramPerTick, snapshotTimeoutMinutes, null);
    }

    @Autowired
    public OutboundCampaignRunner(OutboundCampaignRepository campaignRepository,
            OutboundCampaignRecipientRepository recipientRepository,
            ConversationRepository conversationRepository,
            CampaignAudienceResolver audienceResolver,
            CampaignSenderValidator senderValidator,
            List<CampaignChannelDispatcher> dispatcherList,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${app.outbound.email.per-tick:10}") int emailPerTick,
            @Value("${app.outbound.telegram.per-tick:20}") int telegramPerTick,
            @Value("${app.outbound.snapshot-timeout-minutes:15}") long snapshotTimeoutMinutes,
            PlanEntitlementGuard planEntitlementGuard) {
        this.campaignRepository = campaignRepository;
        this.recipientRepository = recipientRepository;
        this.conversationRepository = conversationRepository;
        this.audienceResolver = audienceResolver;
        this.senderValidator = senderValidator;
        dispatcherList.forEach(dispatcher -> dispatchers.put(dispatcher.channel(), dispatcher));
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.emailPerTick = emailPerTick;
        this.telegramPerTick = telegramPerTick;
        this.snapshotTimeout = Duration.ofMinutes(Math.max(1, snapshotTimeoutMinutes));
        this.planEntitlementGuard = planEntitlementGuard;
    }

    public boolean claim(String campaignId) {
        if (planEntitlementGuard != null) {
            OutboundCampaign campaign = campaignRepository.findById(campaignId).orElse(null);
            if (campaign == null) {
                return false;
            }
            PlanEntitlementGuard.FeatureCheckResult check =
                    planEntitlementGuard.checkFeature(campaign.getTenantId(), "OUTBOUND");
            if (check == PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE) {
                log.warn("Deferring claim for outbound campaign={} tenant={} because entitlements are temporarily unavailable",
                        campaignId, campaign.getTenantId());
                return false;
            }
            if (check == PlanEntitlementGuard.FeatureCheckResult.DENIED) {
                tx.executeWithoutResult(status -> campaignRepository.pauseById(campaignId, clock.instant()));
                log.info("Paused scheduled outbound campaign={} because tenant={} no longer has OUTBOUND entitlement",
                        campaignId, campaign.getTenantId());
                return false;
            }
        }
        Integer updated = tx.execute(status -> campaignRepository.claimDue(campaignId, clock.instant()));
        return updated != null && updated == 1;
    }

    public void processTick(String campaignId) {
        OutboundCampaign campaign = campaignRepository.findById(campaignId).orElse(null);
        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return;
        }
        if (planEntitlementGuard != null) {
            PlanEntitlementGuard.FeatureCheckResult check =
                    planEntitlementGuard.checkFeature(campaign.getTenantId(), "OUTBOUND");
            if (check == PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE) {
                log.warn("Deferring tick for active outbound campaign={} tenant={} because entitlements are temporarily unavailable",
                        campaignId, campaign.getTenantId());
                return;
            }
            if (check == PlanEntitlementGuard.FeatureCheckResult.DENIED) {
                tx.executeWithoutResult(status -> campaignRepository.pauseById(campaignId, clock.instant()));
                log.info("Paused active outbound campaign={} because tenant={} no longer has OUTBOUND entitlement",
                        campaignId, campaign.getTenantId());
                return;
            }
        }
        if (!recipientRepository.existsByCampaign_Id(campaignId)) {
            try {
                snapshotRecipients(campaign);
            } catch (AppException ex) {
                fail(campaignId, ex.getErrorCode().getMessage());
                return;
            } catch (RuntimeException ex) {
                if (snapshotExpired(campaign)) {
                    log.warn("Bỏ chiến dịch {} vì quá {} phút vẫn không lấy được danh sách người nhận: {}",
                            campaignId, snapshotTimeout.toMinutes(), ex.getMessage());
                    fail(campaignId, ErrorCode.CAMPAIGN_AUDIENCE_UNAVAILABLE.getMessage());
                    return;
                }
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

    private record Step(boolean proceed, PreparedDelivery delivery) {
        static final Step STOP = new Step(false, null);
        static final Step SKIP = new Step(true, null);
    }

    private boolean dispatchOne(String campaignId, String recipientId, CampaignSenderValidator.Sender sender) {
        Step step;
        try {
            step = tx.execute(status -> {
                OutboundCampaign campaign = campaignRepository.findById(campaignId).orElse(null);
                if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
                    return Step.STOP;
                }
                if (recipientRepository.claimPending(recipientId, clock.instant()) != 1) {
                    return Step.SKIP;
                }
                OutboundCampaign current = campaignRepository.findById(campaignId).orElseThrow();
                OutboundCampaignRecipient recipient = recipientRepository.findById(recipientId).orElseThrow();
                PreparedDelivery delivery = dispatchers.get(current.getChannel()).prepare(current, recipient, sender);
                recipientRepository.save(recipient);
                return new Step(true, delivery);
            });
        } catch (RuntimeException ex) {
            log.warn("Chuẩn bị gửi chiến dịch {} cho người nhận {} thất bại", campaignId, recipientId, ex);
            markFailed(recipientId, DELIVERY_FAILED, ex instanceof EmptyCampaignContentException
                    ? RecipientFailureReason.EMPTY_CONTENT : RecipientFailureReason.DELIVERY_FAILED);
            return true;
        }
        if (step == null || !step.proceed()) {
            return false;
        }
        if (step.delivery() == null) {
            return true;
        }

        DeliveryOutcome outcome;
        try {
            outcome = step.delivery().deliver();
        } catch (RuntimeException ex) {
            log.warn("Không xác định được kết quả gửi chiến dịch {} cho người nhận {}", campaignId, recipientId, ex);
            outcome = DeliveryOutcome.DISPATCHED;
        }
        try {
            recordOutcome(campaignId, recipientId, step.delivery(), outcome);
        } catch (RuntimeException ex) {
            log.error("Không ghi được kết quả {} của chiến dịch {} cho người nhận {}", outcome, campaignId,
                    recipientId, ex);
        }
        return true;
    }

    private void recordOutcome(String campaignId, String recipientId, PreparedDelivery delivery,
            DeliveryOutcome outcome) {
        if (outcome == DeliveryOutcome.SENT) {
            tx.executeWithoutResult(status -> recipientRepository.markSentIfDispatched(recipientId, clock.instant()));
        } else if (outcome == DeliveryOutcome.REJECTED) {
            tx.executeWithoutResult(status -> {
                if (recipientRepository.markFailedIfDispatched(recipientId, DELIVERY_FAILED,
                        RecipientFailureReason.DELIVERY_FAILED) == 1
                        && delivery.createdConversation()) {
                    discardConversation(campaignId, recipientId, delivery.conversationId());
                }
            });
        }
    }

    private void discardConversation(String campaignId, String recipientId, String conversationId) {
        if (conversationId == null) {
            return;
        }
        conversationRepository.findById(conversationId)
                .filter(conversation -> conversation.getStatus() == ConversationStatus.RESOLVED
                        && campaignId.equals(conversation.getOutboundCampaignId()))
                .ifPresent(conversation -> {
                    conversationRepository.delete(conversation);
                    recipientRepository.detachConversation(recipientId);
                });
    }

    private boolean snapshotExpired(OutboundCampaign campaign) {
        Instant startedAt = campaign.getStartedAt();
        return startedAt != null && !startedAt.plus(snapshotTimeout).isAfter(clock.instant());
    }

    private void markFailed(String recipientId, String error, RecipientFailureReason reason) {
        tx.executeWithoutResult(status -> recipientRepository.findById(recipientId).ifPresent(recipient -> {
            recipient.setStatus(RecipientStatus.FAILED);
            recipient.setError(truncate(error));
            recipient.setFailureReason(reason);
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
