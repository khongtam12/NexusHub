package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.dto.response.PageResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import iuh.fit.conversationservice.outbound.dto.AudiencePreviewRequest;
import iuh.fit.conversationservice.outbound.dto.AudiencePreviewResponse;
import iuh.fit.conversationservice.outbound.dto.CampaignRecipientResponse;
import iuh.fit.conversationservice.outbound.dto.CampaignRequest;
import iuh.fit.conversationservice.outbound.dto.CampaignResponse;
import iuh.fit.conversationservice.outbound.dto.ScheduleCampaignRequest;
import iuh.fit.conversationservice.outbound.dto.TestSendRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OutboundCampaignService {

    private static final int MAX_NAME_LENGTH = 150;
    private static final int MAX_SUBJECT_LENGTH = 255;
    private static final int MAX_TELEGRAM_BODY_LENGTH = 4000;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Duration SCHEDULE_TOLERANCE = Duration.ofMinutes(1);
    private static final String TEST_UNSUBSCRIBE_TOKEN = "preview";
    private static final String COPY_SUFFIX = " (bản sao)";
    private static final int MAX_COPY_ATTEMPTS = 50;
    private static final Pattern EMAIL =Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final OutboundCampaignRepository campaignRepository;
    private final OutboundCampaignRecipientRepository recipientRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final TeamInboxChannelMappingRepository inboxChannelMappingRepository;
    private final CampaignSenderValidator senderValidator;
    private final CampaignAudienceResolver audienceResolver;
    private final CampaignContentRenderer renderer;
    private final EmailCampaignDispatcher emailDispatcher;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<CampaignResponse> list(String tenantId, CampaignStatus status, CampaignChannel channel,
            int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        Page<OutboundCampaign> result = campaignRepository.search(tenantId, status, channel, pageable);
        Stats stats = stats(result.getContent().stream().map(OutboundCampaign::getId).toList());
        return PageResponse.<CampaignResponse>builder()
                .items(result.getContent().stream().map(campaign -> toResponse(campaign, stats)).toList())
                .totalItems(result.getTotalElements())
                .page(result.getNumber())
                .size(result.getSize())
                .totalPages(result.getTotalPages())
                .hasNext(result.hasNext())
                .hasPrevious(result.hasPrevious())
                .build();
    }

    @Transactional(readOnly = true)
    public CampaignResponse get(String tenantId, String id) {
        OutboundCampaign campaign = require(tenantId, id);
        return toResponse(campaign, stats(List.of(id)));
    }

    @Transactional(readOnly = true)
    public PageResponse<CampaignRecipientResponse> recipients(String tenantId, String id, RecipientStatus status,
            int page, int size) {
        require(tenantId, id);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        Page<OutboundCampaignRecipient> result = status == null
                ? recipientRepository.findByCampaign_IdOrderByContactNameAsc(id, pageable)
                : recipientRepository.findByCampaign_IdAndStatusOrderByContactNameAsc(id, status, pageable);
        return PageResponse.<CampaignRecipientResponse>builder()
                .items(result.getContent().stream().map(OutboundCampaignService::toRecipientResponse).toList())
                .totalItems(result.getTotalElements())
                .page(result.getNumber())
                .size(result.getSize())
                .totalPages(result.getTotalPages())
                .hasNext(result.hasNext())
                .hasPrevious(result.hasPrevious())
                .build();
    }

    @Transactional(readOnly = true)
    public byte[] exportRecipientsCsv(String tenantId, String id, ZoneId zone) {
        require(tenantId, id);
        return CampaignRecipientCsvWriter.write(recipientRepository.findByCampaign_IdOrderByContactNameAscIdAsc(id), zone);
    }

    @Transactional
    public CampaignResponse create(String tenantId, String userId, CampaignRequest request) {
        String name = validName(request.getName());
        if (campaignRepository.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw new AppException(ErrorCode.CAMPAIGN_NAME_DUPLICATED);
        }
        Instant now = clock.instant();
        OutboundCampaign campaign = OutboundCampaign.builder()
                .tenantId(tenantId)
                .status(CampaignStatus.DRAFT)
                .createdBy(userId)
                .createdAt(now)
                .build();
        apply(campaign, tenantId, name, request, now);
        return toResponse(campaignRepository.save(campaign), Stats.EMPTY);
    }

    @Transactional
    public CampaignResponse update(String tenantId, String id, CampaignRequest request) {
        OutboundCampaign campaign = requireDraft(tenantId, id);
        String name = validName(request.getName());
        if (campaignRepository.existsByTenantIdAndNameIgnoreCaseAndIdNot(tenantId, name, id)) {
            throw new AppException(ErrorCode.CAMPAIGN_NAME_DUPLICATED);
        }
        apply(campaign, tenantId, name, request, clock.instant());
        return toResponse(campaignRepository.save(campaign), Stats.EMPTY);
    }

    @Transactional
    public void delete(String tenantId, String id) {
        campaignRepository.delete(requireDraft(tenantId, id));
    }

    public AudiencePreviewResponse preview(String tenantId, AudiencePreviewRequest request) {
        senderValidator.requireChannel(tenantId, request.getChannelId(), request.getChannel());
        CampaignAudienceResolver.Audience audience = audienceResolver.resolve(tenantId, request.getChannel(),
                request.getChannelId(), request.getSegmentId());
        return AudiencePreviewResponse.builder()
                .total(audience.candidates().size())
                .eligible(audience.eligibleCount())
                .skipped(audience.skippedByReason())
                .build();
    }

    public void sendTest(String tenantId, String id, TestSendRequest request) {
        OutboundCampaign campaign = require(tenantId, id);
        String email = request == null || request.getEmail() == null ? null : request.getEmail().trim();
        if (campaign.getChannel() != CampaignChannel.EMAIL || email == null || !EMAIL.matcher(email).matches()) {
            throw new AppException(ErrorCode.CAMPAIGN_TEST_NOT_SUPPORTED);
        }
        CampaignSenderValidator.Sender sender = senderValidator.requireSendable(tenantId, campaign.getChannelId(),
                CampaignChannel.EMAIL);
        OutboundCampaignRecipient sample = OutboundCampaignRecipient.builder()
                .contactName("Test")
                .address(email)
                .unsubscribeToken(TEST_UNSUBSCRIBE_TOKEN)
                .build();
        CampaignContentRenderer.EmailContent content =
                renderer.renderEmail("[Test] " + campaign.getSubject(), campaign.getBody(), sample);
        emailDispatcher.sendTest(tenantId, campaign.senderId(), sender.mailbox(), email, content);
    }

    @Transactional
    public CampaignResponse schedule(String tenantId, String id, ScheduleCampaignRequest request) {
        OutboundCampaign campaign = requireDraft(tenantId, id);
        Instant now = clock.instant();
        Instant scheduledAt = request == null || request.getScheduledAt() == null ? now : request.getScheduledAt();
        if (scheduledAt.isBefore(now.minus(SCHEDULE_TOLERANCE))) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_SCHEDULE);
        }
        senderValidator.requireSendable(tenantId, campaign.getChannelId(), campaign.getChannel());
        audienceResolver.requireContactSegment(tenantId, campaign.getSegmentId());
        campaign.setStatus(CampaignStatus.SCHEDULED);
        campaign.setScheduledAt(scheduledAt);
        campaign.setUpdatedAt(now);
        return toResponse(campaignRepository.save(campaign), Stats.EMPTY);
    }

    @Transactional
    public CampaignResponse cancel(String tenantId, String id) {
        OutboundCampaign campaign = require(tenantId, id);
        if (campaign.getStatus() != CampaignStatus.SCHEDULED
                && campaign.getStatus() != CampaignStatus.PAUSED
                && campaign.getStatus() != CampaignStatus.SENDING) {
            throw new AppException(ErrorCode.CAMPAIGN_NOT_CANCELLABLE);
        }
        Instant now = clock.instant();
        campaign.setStatus(CampaignStatus.CANCELLED);
        campaign.setFinishedAt(now);
        campaign.setUpdatedAt(now);
        OutboundCampaign saved = campaignRepository.save(campaign);
        return toResponse(saved, stats(List.of(saved.getId())));
    }

    @Transactional
    public CampaignResponse unschedule(String tenantId, String id) {
        OutboundCampaign campaign = require(tenantId, id);
        if (campaign.getStatus() != CampaignStatus.SCHEDULED && campaign.getStatus() != CampaignStatus.PAUSED) {
            throw new AppException(ErrorCode.CAMPAIGN_NOT_UNSCHEDULABLE);
        }
        campaign.setStatus(CampaignStatus.DRAFT);
        campaign.setScheduledAt(null);
        campaign.setUpdatedAt(clock.instant());
        return toResponse(campaignRepository.save(campaign), Stats.EMPTY);
    }

    @Transactional
    public CampaignResponse duplicate(String tenantId, String userId, String id) {
        OutboundCampaign source = require(tenantId, id);
        Instant now = clock.instant();
        TeamInbox replyInbox = source.getReplyInbox() != null && !source.getReplyInbox().isArchived()
                ? source.getReplyInbox() : null;
        OutboundCampaign copy = OutboundCampaign.builder()
                .tenantId(tenantId)
                .name(copyName(tenantId, source.getName()))
                .channel(source.getChannel())
                .channelId(source.getChannelId())
                .segmentId(source.getSegmentId())
                .replyInbox(replyInbox)
                .subject(source.getSubject())
                .body(source.getBody())
                .status(CampaignStatus.DRAFT)
                .createdBy(userId)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return toResponse(campaignRepository.save(copy), Stats.EMPTY);
    }

    private String copyName(String tenantId, String sourceName) {
        String base = sourceName == null ? "" : sourceName.trim();
        for (int attempt = 1; attempt <= MAX_COPY_ATTEMPTS; attempt++) {
            String suffix = attempt == 1 ? COPY_SUFFIX : " (bản sao " + attempt + ")";
            String prefix = base.length() + suffix.length() > MAX_NAME_LENGTH
                    ? base.substring(0, MAX_NAME_LENGTH - suffix.length()).trim()
                    : base;
            String candidate = prefix + suffix;
            if (!campaignRepository.existsByTenantIdAndNameIgnoreCase(tenantId, candidate)) {
                return candidate;
            }
        }
        throw new AppException(ErrorCode.CAMPAIGN_NAME_DUPLICATED);
    }

    private void apply(OutboundCampaign campaign, String tenantId, String name, CampaignRequest request, Instant now) {
        if (request.getChannel() == null) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_CHANNEL);
        }
        senderValidator.requireChannel(tenantId, request.getChannelId(), request.getChannel());
        audienceResolver.requireContactSegment(tenantId, request.getSegmentId());
        String body = request.getBody() == null ? "" : request.getBody().trim();
        String subject = request.getSubject() == null ? null : request.getSubject().trim();
        if (body.isEmpty()
                || (request.getChannel() == CampaignChannel.TELEGRAM && body.length() > MAX_TELEGRAM_BODY_LENGTH)
                || (request.getChannel() == CampaignChannel.EMAIL
                        && (subject == null || subject.isEmpty() || subject.length() > MAX_SUBJECT_LENGTH))) {
            throw new AppException(ErrorCode.CAMPAIGN_CONTENT_REQUIRED);
        }
        campaign.setName(name);
        campaign.setChannel(request.getChannel());
        campaign.setChannelId(request.getChannelId());
        campaign.setSegmentId(request.getSegmentId());
        campaign.setReplyInbox(resolveReplyInbox(tenantId, request.getReplyInboxId(), request.getChannelId()));
        campaign.setSubject(request.getChannel() == CampaignChannel.EMAIL ? subject : null);
        campaign.setBody(body);
        campaign.setUpdatedAt(now);
    }

    private TeamInbox resolveReplyInbox(String tenantId, String replyInboxId, String channelId) {
        if (replyInboxId != null && !replyInboxId.isBlank()) {
            return teamInboxRepository.findById(replyInboxId)
                    .filter(inbox -> tenantId.equals(inbox.getTenantId()) && !inbox.isArchived())
                    .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_INVALID_INBOX));
        }
        return inboxChannelMappingRepository.findByChannelId(channelId)
                .map(TeamInboxChannelMapping::getInbox)
                .filter(inbox -> tenantId.equals(inbox.getTenantId()) && !inbox.isArchived())
                .or(() -> teamInboxRepository.findByTenantIdAndIsDefaultTrue(tenantId))
                .orElse(null);
    }

    private OutboundCampaign require(String tenantId, String id) {
        return campaignRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_NOT_FOUND));
    }

    private OutboundCampaign requireDraft(String tenantId, String id) {
        OutboundCampaign campaign = require(tenantId, id);
        if (campaign.getStatus() != CampaignStatus.DRAFT && campaign.getStatus() != CampaignStatus.PAUSED) {
            throw new AppException(ErrorCode.CAMPAIGN_NOT_EDITABLE);
        }
        return campaign;
    }

    private static String validName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new AppException(ErrorCode.CAMPAIGN_NAME_REQUIRED);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new AppException(ErrorCode.CAMPAIGN_NAME_TOO_LONG);
        }
        return name;
    }

    private record Stats(Map<String, Map<RecipientStatus, Long>> counts, Map<String, Long> replied) {
        static final Stats EMPTY = new Stats(Map.of(), Map.of());
    }

    private Stats stats(Collection<String> campaignIds) {
        if (campaignIds.isEmpty()) {
            return Stats.EMPTY;
        }
        Map<String, Map<RecipientStatus, Long>> counts = new HashMap<>();
        recipientRepository.countByStatus(campaignIds).forEach(row -> counts
                .computeIfAbsent(row.getCampaignId(), key -> new EnumMap<>(RecipientStatus.class))
                .put(row.getStatus(), row.getTotal()));
        Map<String, Long> replied = new HashMap<>();
        recipientRepository.countReplied(campaignIds).forEach(row -> replied.put(row.getCampaignId(), row.getTotal()));
        return new Stats(counts, replied);
    }

    private static CampaignResponse toResponse(OutboundCampaign campaign, Stats stats) {
        TeamInbox inbox = campaign.getReplyInbox();
        return CampaignResponse.builder()
                .id(campaign.getId())
                .name(campaign.getName())
                .channel(campaign.getChannel())
                .channelId(campaign.getChannelId())
                .segmentId(campaign.getSegmentId())
                .replyInboxId(inbox == null ? null : inbox.getId())
                .replyInboxName(inbox == null ? null : inbox.getName())
                .subject(campaign.getSubject())
                .body(campaign.getBody())
                .status(campaign.getStatus())
                .scheduledAt(campaign.getScheduledAt())
                .startedAt(campaign.getStartedAt())
                .finishedAt(campaign.getFinishedAt())
                .failureReason(campaign.getFailureReason())
                .createdBy(campaign.getCreatedBy())
                .createdAt(campaign.getCreatedAt())
                .updatedAt(campaign.getUpdatedAt())
                .recipientCounts(stats.counts().getOrDefault(campaign.getId(), Map.of()))
                .repliedCount(stats.replied().getOrDefault(campaign.getId(), 0L))
                .build();
    }

    static RecipientFailureReason publicFailureReason(OutboundCampaignRecipient recipient) {
        if (recipient.getStatus() != RecipientStatus.FAILED) {
            return null;
        }
        return recipient.getFailureReason() != null ? recipient.getFailureReason() : RecipientFailureReason.DELIVERY_FAILED;
    }

    private static CampaignRecipientResponse toRecipientResponse(OutboundCampaignRecipient recipient) {
        return CampaignRecipientResponse.builder()
                .id(recipient.getId())
                .contactId(recipient.getContactId())
                .contactName(recipient.getContactName())
                .address(recipient.getAddress())
                .status(recipient.getStatus())
                .skipReason(recipient.getSkipReason())
                .failureReason(publicFailureReason(recipient))
                .conversationId(recipient.getConversationId())
                .dispatchedAt(recipient.getDispatchedAt())
                .sentAt(recipient.getSentAt())
                .repliedAt(recipient.getRepliedAt())
                .build();
    }
}
