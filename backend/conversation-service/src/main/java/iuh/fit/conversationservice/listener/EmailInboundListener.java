package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.event.EmailAttachmentDto;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.event.EmailProcessingFailedEvent;
import iuh.fit.conversationservice.dto.request.SaveEmailMessageRequest;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import iuh.fit.conversationservice.service.ConversationTransitionRecorder;
import iuh.fit.conversationservice.service.EmailAutoReplyService;
import iuh.fit.conversationservice.service.TicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailInboundListener {

    private final ConversationRepository conversationRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final ChannelClient channelClient;
    private final ContactServiceClient contactServiceClient;
    private final RabbitTemplate rabbitTemplate;
    private final String EMAIL_SAVE_TOPIC = "message:email-save-topic";
    private final EmailAutoReplyService emailAutoReplyService;
    private final ConversationTransitionRecorder transitionRecorder;
    private final TicketService ticketService;
    private static final String REPLY_CLOSED_POLICY = "replyClosedConversationPolicy";
    private static final String CREATE_NEW_ON_CLOSED_REPLY = "CREATE_NEW";
    private static final String SPLIT_ON_SUBJECT_CHANGE = "splitConversationsOnSubjectChange";
    private static final Pattern SUBJECT_PREFIX_PATTERN = Pattern.compile("^(?:(?:re|fwd|fw)\\s*:\\s*)+",
            Pattern.CASE_INSENSITIVE);

    @RabbitListener(queues = "email.inbound")
    @Transactional
    public void handle(EmailInboundEvent event) {
        log.info("[EmailInbound] Processing email to: {}, subject: '{}'", event.getTo(), event.getSubject());
        String channelEmail = event.getTo();

        if (channelEmail == null || channelEmail.isBlank()) {
            channelEmail = event.getMailboxEmail();
        }
        EmailChannelVerificationResponse channelInfo = channelClient.verifyEmailChannel(channelEmail).getBody();
        if (channelInfo == null
                || !Boolean.TRUE.equals(channelInfo.getValid())
                || !Boolean.TRUE.equals(channelInfo.getIsActive())) {
            publishProcessingFailed(
                    event,
                    null,
                    null,
                    "EMAIL_CHANNEL_INVALID_OR_INACTIVE");

            log.warn("[EmailInbound] DROP EMAIL: Kênh {} không hợp lệ hoặc đang bị TẮT!", event.getTo());
            return;
        }

        String currentChannelId = resolveCurrentChannelId(event, channelInfo);
        if (!sameNonBlank(event.getTenantId(), channelInfo.getTenantId())) {
            publishProcessingFailed(
                    event,
                    channelInfo.getTenantId(),
                    null,
                    "EMAIL_TENANT_MISMATCH");

            log.warn("[EmailInbound] DROP EMAIL: eventTenantId={} activeTenantId={} mailbox={}",
                    event.getTenantId(),
                    channelInfo.getTenantId(),
                    channelEmail);
            return;
        }

        if (!sameNonBlankChannel(event.getChannelId(), channelInfo.getChannelId())) {
            publishProcessingFailed(
                    event,
                    channelInfo.getTenantId(),
                    null,
                    "EMAIL_CHANNEL_MISMATCH");

            log.warn("[EmailInbound] DROP EMAIL: eventChannelId={} activeChannelId={} mailbox={}",
                    event.getChannelId(),
                    channelInfo.getChannelId(),
                    channelEmail);
            return;
        }

        String tenantId = channelInfo.getTenantId();
        String targetInboxId = channelInfo.getTargetInboxId();
        String conversationId = null;
        try {

            String senderName = cleanName(event.getFrom());

            String contactId = contactServiceClient.getOrCreateEmailContact(
                    tenantId,
                    event.getFromAddress(),
                    senderName);

            ConversationResolution resolution = findOrCreate(
                    event,
                    tenantId,
                    contactId,
                    targetInboxId,
                    currentChannelId,
                    createsNewOnClosedReply(channelInfo),
                    splitsOnSubjectChange(channelInfo));
            Conversation conv = resolution.conversation();
            boolean firstMessageInConversation = resolution.created();
            conversationId = conv.getId();
            ConversationStatus statusBeforeReply = conv.getStatus();
            String assigneeBeforeReply = conv.getAssignedAgentId();
            boolean reopenClosed = statusBeforeReply == ConversationStatus.RESOLVED;
            if (reopenClosed) {
                conv.setStatus(isBlank(assigneeBeforeReply)
                        ? ConversationStatus.PENDING_AGENT
                        : ConversationStatus.AGENT_HANDLED);
                conv.setClosedAt(null);
            }
            String lastMessagePreview = buildEmailPreview(event);

            if (isBlank(conv.getChannelId()) && !isBlank(currentChannelId)) {
                conv.setChannelId(currentChannelId);
            }
            conv.setEmailFrom(event.getFromAddress());
            conv.setEmailMailbox(resolveMailboxEmail(event));
            conv.setMailboxConnectionId(event.getMailboxConnectionId());
            conv.setEmailSubject(event.getSubject());
            conv.setLastMessageContent(lastMessagePreview);
            LocalDateTime receivedAt = event.getReceivedAt() != null
                    ? LocalDateTime.ofInstant(
                            event.getReceivedAt(),
                            ZoneOffset.UTC)
                    : LocalDateTime.now(ZoneOffset.UTC);

            conv.setLastMessageSentAt(receivedAt);
            // conv.setLastMessageSentAt(LocalDateTime.now(ZoneOffset.UTC));
            conv.setLastMessageSenderType("CUSTOMER");
            conv.setUnreadCount(conv.getUnreadCount() + 1);
            conversationRepository.save(conv);
            if (reopenClosed) {
                transitionRecorder.record(conv, statusBeforeReply, assigneeBeforeReply,
                        StateTrigger.CUSTOMER_NEW_MESSAGE,
                        conv.getOutboundCampaignId() != null
                                ? "Khách hàng trả lời email chiến dịch"
                                : "Khách hàng trả lời hội thoại email đã đóng");
            }
            if (firstMessageInConversation) {
                createTicketIfEnabled(conv, channelInfo, event);
            }
            // System.out.println("Mail conversation saved"+conv);
            String contentHtml = event.getHtmlBody() != null ? event.getHtmlBody() : "";
            String contentText = event.getTextBody() != null ? event.getTextBody() : "";

            SaveEmailMessageRequest rq = SaveEmailMessageRequest.builder()
                    .conversationId(conv.getId())
                    .tenantId(tenantId)
                    .direction("INBOUND")
                    .senderType("CUSTOMER")
                    .senderId(contactId)
                    .senderName(senderName)
                    .messageType("EMAIL")
                    .receivedAt(event.getReceivedAt())
                    .content(contentText)
                    .contentHtml(contentHtml)
                    .channelMessageId(event.getMessageId())
                    .rawEmailStorageKey(event.getRawEmailStorageKey())
                    .rawEmailUrl(event.getRawEmailUrl())
                    .attachments(event.getAttachments())
                    .payload(buildEmailPayload(event))
                    .build();
            publishAfterCommit(rq, conv.getId());

            log.info("[EmailInbound] Successfully handled email. conversationId={}, contactId={}", conv.getId(),
                    contactId);
            boolean autoReplyEnabled;
            try {
                autoReplyEnabled = Boolean.TRUE.equals(
                        channelClient.isAutoReplyEnabled(conv.getTenantId(), "EMAIL"));
            } catch (Exception ex) {
                log.warn(
                        "[EmailInbound] Cannot check auto-reply setting. Skip auto reply. tenantId={}, conversationId={}",
                        conv.getTenantId(),
                        conv.getId(),
                        ex);
                return;
            }

            if (!autoReplyEnabled) {
                log.info(
                        "[EmailInbound] Auto reply disabled. Skip auto reply. tenantId={}, conversationId={}",
                        conv.getTenantId(),
                        conv.getId());
                return;
            }

            emailAutoReplyService.tryAutoReply(conv, event, firstMessageInConversation);
        } catch (Exception e) {
            publishProcessingFailed(
                    event,
                    tenantId,
                    conversationId,
                    "CONVERSATION_PROCESSING_FAILED: " + e.getMessage());

            log.error("[EmailInbound] Failed to process email: {}", e.getMessage(), e);
        }
    }

    private void publishAfterCommit(SaveEmailMessageRequest rq, String conversationId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    rabbitTemplate.convertAndSend(EMAIL_SAVE_TOPIC, rq);
                    log.info("[EmailInbound] Published message save event after commit conversationId={}",
                            conversationId);
                }
            });
            return;
        }
        rabbitTemplate.convertAndSend(EMAIL_SAVE_TOPIC, rq);
        log.info("[EmailInbound] Published message save event conversationId={}", conversationId);
    }

    private void publishProcessingFailed(
            EmailInboundEvent event,
            String tenantId,
            String conversationId,
            String reason) {
        try {
            EmailProcessingFailedEvent failedEvent = EmailProcessingFailedEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .tenantId(tenantId)
                    .mailboxEmail(event.getMailboxEmail())
                    .messageId(event.getMessageId())
                    .conversationId(conversationId)
                    .source("CONVERSATION_SERVICE")
                    .reason(reason)
                    .storageKeys(extractStorageKeys(event))
                    .occurredAt(Instant.now().toString())
                    .build();

            rabbitTemplate.convertAndSend(
                    "email.processing.failed",
                    failedEvent);

            log.info(
                    "[EmailInbound] Published processing failed event messageId={}",
                    event.getMessageId());
        } catch (Exception publishError) {
            log.error(
                    "[EmailInbound] Failed to publish compensation event: {}",
                    publishError.getMessage(),
                    publishError);
            throw new IllegalStateException("Could not publish compensation event", publishError);
        }
    }

    private List<String> extractStorageKeys(
            EmailInboundEvent event) {
        if (event == null || event.getAttachments() == null) {
            return List.of();
        }

        return event.getAttachments()
                .stream()
                .map(EmailAttachmentDto::getStorageKey)
                .filter(key -> key != null && !key.isBlank())
                .distinct()
                .toList();
    }

    private ConversationResolution findOrCreate(EmailInboundEvent event, String tenantId, String contactId,
            String targetInboxId, String currentChannelId, boolean createNewOnClosedReply,
            boolean splitOnSubjectChange) {
        if (event.getThreadId() != null && !event.getThreadId().isBlank()) {
            List<Conversation> byThread = findExistingEmailConversationsByThread(
                    tenantId,
                    event.getThreadId(),
                    currentChannelId,
                    event.getMailboxConnectionId());
            if (!byThread.isEmpty()) {
                Optional<Conversation> matched = pickMatchingConversation(
                        byThread, event.getSubject(), splitOnSubjectChange);
                if (matched.isEmpty() || startsNewConversation(matched.get(), createNewOnClosedReply)) {
                    return createConversation(event, tenantId, contactId, targetInboxId, currentChannelId,
                            event.getThreadId());
                }
                return new ConversationResolution(matched.get(), false);
            }
        }

        if (event.getInReplyTo() != null && !event.getInReplyTo().isBlank()) {
            List<Conversation> byReply = findExistingEmailConversationsByThread(
                    tenantId,
                    event.getInReplyTo(),
                    currentChannelId,
                    event.getMailboxConnectionId());
            if (!byReply.isEmpty()) {
                Optional<Conversation> matched = pickMatchingConversation(
                        byReply, event.getSubject(), splitOnSubjectChange);
                if (matched.isEmpty() || startsNewConversation(matched.get(), createNewOnClosedReply)) {
                    return createConversation(event, tenantId, contactId, targetInboxId, currentChannelId,
                            event.getMessageId());
                }
                Conversation conv = matched.get();
                if (event.getMessageId() != null && !event.getMessageId().isBlank()) {
                    conv.setEmailThreadId(event.getMessageId());
                    conversationRepository.save(conv);
                }
                return new ConversationResolution(conv, false);
            }
        }

        List<Conversation> activeEmailConvs = findActiveEmailConversationsForCurrentChannel(
                tenantId,
                contactId,
                currentChannelId,
                event.getMailboxConnectionId());

        if (!activeEmailConvs.isEmpty()) {
            Optional<Conversation> matched = pickMatchingConversation(
                    activeEmailConvs, event.getSubject(), splitOnSubjectChange);
            if (matched.isPresent()) {
                Conversation activeConv = matched.get();
                if (event.getMessageId() != null && !event.getMessageId().isBlank()) {
                    activeConv.setEmailThreadId(event.getMessageId());
                    conversationRepository.save(activeConv);
                }
                return new ConversationResolution(activeConv, false);
            }
        }

        return createConversation(event, tenantId, contactId, targetInboxId, currentChannelId,
                event.getMessageId());
    }

    private Optional<Conversation> pickMatchingConversation(
            List<Conversation> candidates,
            String incomingSubject,
            boolean splitOnSubjectChange) {
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        if (!splitOnSubjectChange) {
            return Optional.of(candidates.get(0));
        }
        return candidates.stream()
                .filter(conv -> !hasDifferentSubject(conv, incomingSubject))
                .findFirst();
    }

    private boolean startsNewConversation(Conversation conversation, boolean createNewOnClosedReply) {
        return createNewOnClosedReply
                && conversation.getStatus() == ConversationStatus.RESOLVED
                && conversation.getOutboundCampaignId() == null;
    }

    private boolean createsNewOnClosedReply(EmailChannelVerificationResponse channelInfo) {
        Map<String, Object> config = channelInfo.getConfig();
        return config != null && CREATE_NEW_ON_CLOSED_REPLY.equals(config.get(REPLY_CLOSED_POLICY));
    }

    private boolean splitsOnSubjectChange(EmailChannelVerificationResponse channelInfo) {
        Map<String, Object> config = channelInfo.getConfig();
        if (config == null) {
            return false;
        }
        Object value = config.get(SPLIT_ON_SUBJECT_CHANGE);
        return Boolean.TRUE.equals(value) || (value instanceof String s && Boolean.parseBoolean(s));
    }

    private boolean hasDifferentSubject(Conversation conversation, String incomingSubject) {
        String existingNorm = normalizeSubject(conversation.getEmailSubject());
        String incomingNorm = normalizeSubject(incomingSubject);
        if (existingNorm.isEmpty() || incomingNorm.isEmpty()) {
            return false;
        }
        return !existingNorm.equals(incomingNorm);
    }

    static String normalizeSubject(String subject) {
        if (subject == null) {
            return "";
        }
        String stripped = SUBJECT_PREFIX_PATTERN.matcher(subject.trim()).replaceFirst("").trim();
        return stripped.replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private ConversationResolution createConversation(EmailInboundEvent event, String tenantId, String contactId,
            String targetInboxId, String currentChannelId, String threadKey) {
        TeamInbox inbox = null;
        if (targetInboxId != null && !targetInboxId.isBlank()) {
            inbox = teamInboxRepository.findById(targetInboxId).orElse(null);
        }
        LocalDateTime receivedAt = event.getReceivedAt() != null
                ? LocalDateTime.ofInstant(
                        event.getReceivedAt(),
                        ZoneOffset.UTC)
                : LocalDateTime.now(ZoneOffset.UTC);

        Conversation conv = Conversation.builder()
                .tenantId(tenantId)
                .contactId(contactId)
                .channelType("EMAIL")
                .channelId(currentChannelId)
                .inbox(inbox)
                .status(ConversationStatus.PENDING_AGENT)
                .emailSubject(event.getSubject())
                .emailThreadId(threadKey)
                .emailFrom(event.getFromAddress())
                .emailMailbox(resolveMailboxEmail(event))
                .mailboxConnectionId(event.getMailboxConnectionId())
                .lastMessageContent(buildEmailPreview(event))
                .lastMessageSentAt(receivedAt)
                .createdAt(LocalDateTime.now(ZoneOffset.UTC))
                .updatedAt(LocalDateTime.now(ZoneOffset.UTC))
                .unreadCount(0)
                .build();

        Conversation saved = conversationRepository.save(conv);
        transitionRecorder.record(saved, null, null, StateTrigger.CUSTOMER_NEW_MESSAGE, null);
        return new ConversationResolution(saved, true);
    }

    private record ConversationResolution(Conversation conversation, boolean created) {
    }

    private void createTicketIfEnabled(Conversation conv, EmailChannelVerificationResponse channelInfo,
            EmailInboundEvent event) {
        try {
            if (ticketService.createFromInboundEmail(conv, channelInfo.getConfig(), event.getSubject()) != null) {
                log.info("[EmailInbound] Created ticket for conversationId={}", conv.getId());
            }
        } catch (Exception e) {
            log.error("[EmailInbound] Failed to create ticket for conversationId={}", conv.getId(), e);
        }
    }

    private List<Conversation> findExistingEmailConversationsByThread(
            String tenantId,
            String threadId,
            String currentChannelId,
            String mailboxConnectionId) {
        if (!isBlank(currentChannelId)) {
            return conversationRepository
                    .findEmailConversationsByThreadIdAndChannelId(tenantId, threadId, currentChannelId);
        }

        if (!isBlank(mailboxConnectionId)) {
            return conversationRepository
                    .findEmailConversationsByThreadIdAndMailboxConnectionId(tenantId, threadId, mailboxConnectionId);
        }

        return conversationRepository.findByEmailThreadId(threadId)
                .map(List::of)
                .orElseGet(List::of);
    }

    private List<Conversation> findActiveEmailConversationsForCurrentChannel(
            String tenantId,
            String contactId,
            String currentChannelId,
            String mailboxConnectionId) {
        if (!isBlank(currentChannelId)) {
            return conversationRepository.findActiveConversationsByContactIdAndChannelTypeAndChannelId(
                    tenantId,
                    contactId,
                    "EMAIL",
                    currentChannelId);
        }

        if (!isBlank(mailboxConnectionId)) {
            return conversationRepository.findActiveConversationsByContactIdAndChannelTypeAndMailboxConnectionId(
                    tenantId,
                    contactId,
                    "EMAIL",
                    mailboxConnectionId);
        }

        return conversationRepository.findActiveConversationsByContactIdAndChannelType(contactId, "EMAIL");
    }

    private String resolveCurrentChannelId(EmailInboundEvent event, EmailChannelVerificationResponse channelInfo) {
        if (!isBlank(event.getChannelId())) {
            return event.getChannelId();
        }
        return channelInfo != null ? channelInfo.getChannelId() : null;
    }

    private boolean sameNonBlankChannel(String eventChannelId, String activeChannelId) {
        return sameNonBlank(eventChannelId, activeChannelId);
    }

    private boolean sameNonBlank(String first, String second) {
        return isBlank(first)
                || isBlank(second)
                || first.equals(second);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String resolveMailboxEmail(EmailInboundEvent event) {
        if (event.getMailboxEmail() != null && !event.getMailboxEmail().isBlank()) {
            return event.getMailboxEmail();
        }
        return event.getTo();
    }

    private String buildEmailPreview(EmailInboundEvent event) {
        String subject = event.getSubject();
        if (subject != null && !subject.isBlank()) {
            return subject.length() > 255 ? subject.substring(0, 255) : subject;
        }

        String body = event.getTextBody();
        if (body != null && !body.isBlank()) {
            return body.length() > 255 ? body.substring(0, 255) : body;
        }

        return "(no subject)";
    }

    private Map<String, Object> buildEmailPayload(EmailInboundEvent event) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("subject", event.getSubject());
        payload.put("messageId", event.getMessageId());
        payload.put("inReplyTo", event.getInReplyTo() != null ? event.getInReplyTo() : "");
        payload.put("from", event.getFrom());
        payload.put("to", event.getTo());
        payload.put("htmlBody", event.getHtmlBody() != null ? event.getHtmlBody() : "");
        payload.put("textBody", event.getTextBody() != null ? event.getTextBody() : "");
        payload.put("references", resolveReferences(event));
        payload.put("fromAddress", event.getFromAddress());
        payload.put("mailboxEmail", event.getMailboxEmail());
        payload.put("threadId", event.getThreadId());
        return payload;
    }

    private String resolveReferences(EmailInboundEvent event) {
        if (event.getReferences() != null && !event.getReferences().isBlank()) {
            return event.getReferences();
        }
        if (event.getInReplyTo() != null && !event.getInReplyTo().isBlank()) {
            return event.getInReplyTo();
        }
        return event.getMessageId() != null ? event.getMessageId() : "";
    }

    private String cleanName(String raw) {
        if (raw == null || raw.isBlank())
            return "Unknown";
        String cleaned = raw;
        if (cleaned.contains("<")) {
            cleaned = cleaned.substring(0, cleaned.indexOf('<')).trim();
        }
        cleaned = cleaned.replaceAll("^\"|\"$", "").trim();
        return cleaned.isBlank() ? raw : cleaned;
    }
}
