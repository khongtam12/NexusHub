package iuh.fit.conversationservice.outbound.service;

import feign.FeignException;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.SegmentContact;
import iuh.fit.conversationservice.outbound.dto.SegmentContactPage;
import iuh.fit.conversationservice.outbound.dto.SegmentSummary;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Component
public class CampaignAudienceResolver {

    private static final int PAGE_SIZE = 200;
    private static final int LOOKUP_CHUNK = 500;
    private static final String CONTACT_SEGMENT = "CONTACT";
    private static final String TELEGRAM = "TELEGRAM";

    private final ContactServiceClient contactServiceClient;
    private final ConversationRepository conversationRepository;
    private final int maxRecipients;

    public CampaignAudienceResolver(ContactServiceClient contactServiceClient,
            ConversationRepository conversationRepository,
            @Value("${app.outbound.max-recipients:5000}") int maxRecipients) {
        this.contactServiceClient = contactServiceClient;
        this.conversationRepository = conversationRepository;
        this.maxRecipients = maxRecipients;
    }

    public record Candidate(String contactId, String name, String company, String address,
            RecipientSkipReason skipReason) {
        public boolean eligible() {
            return skipReason == null;
        }
    }

    public record Audience(List<Candidate> candidates) {
        public long eligibleCount() {
            return candidates.stream().filter(Candidate::eligible).count();
        }

        public Map<RecipientSkipReason, Long> skippedByReason() {
            Map<RecipientSkipReason, Long> result = new EnumMap<>(RecipientSkipReason.class);
            candidates.stream().filter(candidate -> !candidate.eligible())
                    .forEach(candidate -> result.merge(candidate.skipReason(), 1L, Long::sum));
            return result;
        }
    }

    public SegmentSummary requireContactSegment(String tenantId, String segmentId) {
        if (segmentId == null || segmentId.isBlank()) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
        }
        SegmentSummary segment;
        try {
            segment = contactServiceClient.getSegment(tenantId, segmentId);
        } catch (FeignException ex) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
        }
        if (segment == null || !CONTACT_SEGMENT.equalsIgnoreCase(segment.getEntityType())
                || (segment.getTenantId() != null && !tenantId.equals(segment.getTenantId()))) {
            throw new AppException(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
        }
        return segment;
    }

    public Audience resolve(String tenantId, CampaignChannel channel, String channelId, String segmentId) {
        requireContactSegment(tenantId, segmentId);
        List<SegmentContact> contacts = loadContacts(tenantId, segmentId);
        return channel == CampaignChannel.EMAIL
                ? new Audience(emailCandidates(contacts))
                : new Audience(telegramCandidates(tenantId, channelId, contacts));
    }

    private List<SegmentContact> loadContacts(String tenantId, String segmentId) {
        List<SegmentContact> contacts = new ArrayList<>();
        int page = 0;
        while (true) {
            SegmentContactPage result = fetchPage(tenantId, segmentId, page);
            if (result == null || result.getContent() == null) {
                break;
            }
            if (result.getTotalElements() > maxRecipients) {
                throw new AppException(ErrorCode.CAMPAIGN_TOO_MANY_RECIPIENTS);
            }
            result.getContent().stream().filter(Objects::nonNull)
                    .filter(contact -> contact.getId() != null && !contact.getId().isBlank())
                    .forEach(contacts::add);
            if (contacts.size() > maxRecipients) {
                throw new AppException(ErrorCode.CAMPAIGN_TOO_MANY_RECIPIENTS);
            }
            if (result.isLast() || result.getContent().isEmpty()) {
                break;
            }
            page++;
        }
        return contacts;
    }

    private SegmentContactPage fetchPage(String tenantId, String segmentId, int page) {
        try {
            return contactServiceClient.getSegmentContacts(tenantId, segmentId, page, PAGE_SIZE);
        } catch (FeignException ex) {
            int status = ex.status();
            if (status >= 400 && status < 500 && status != 408 && status != 429) {
                throw new AppException(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
            }
            throw ex;
        }
    }

    private List<Candidate> emailCandidates(List<SegmentContact> contacts) {
        Set<String> seen = new HashSet<>();
        Set<String> seenContacts = new HashSet<>();
        List<Candidate> candidates = new ArrayList<>();
        for (SegmentContact contact : contacts) {
            if (!seenContacts.add(contact.getId())) {
                continue;
            }
            String email = contact.getEmail() == null ? null : contact.getEmail().trim();
            RecipientSkipReason reason = null;
            if (email == null || email.isEmpty()) {
                reason = RecipientSkipReason.NO_EMAIL;
            } else if (Boolean.FALSE.equals(contact.getEmailSubscribed())) {
                reason = RecipientSkipReason.UNSUBSCRIBED;
            } else if (!seen.add(email.toLowerCase(Locale.ROOT))) {
                reason = RecipientSkipReason.DUPLICATE_ADDRESS;
            }
            candidates.add(new Candidate(contact.getId(), contact.getName(), contact.getCompanyName(),
                    email == null || email.isEmpty() ? null : email, reason));
        }
        return candidates;
    }

    private List<Candidate> telegramCandidates(String tenantId, String channelId, List<SegmentContact> contacts) {
        Set<String> withChat = contactsWithChat(tenantId, channelId, contacts);
        Set<String> seenContacts = new HashSet<>();
        List<Candidate> candidates = new ArrayList<>();
        for (SegmentContact contact : contacts) {
            if (!seenContacts.add(contact.getId())) {
                continue;
            }
            List<String> identities = contact.getChannels() == null ? List.of() : contact.getChannels().stream()
                    .filter(Objects::nonNull)
                    .filter(channel -> TELEGRAM.equalsIgnoreCase(channel.getChannelType()))
                    .map(SegmentContact.Channel::getExternalUserId)
                    .filter(id -> id != null && !id.isBlank())
                    .distinct()
                    .toList();
            RecipientSkipReason reason = null;
            if (!withChat.contains(contact.getId()) || identities.isEmpty()) {
                reason = RecipientSkipReason.NO_TELEGRAM_CHAT;
            } else if (identities.size() > 1) {
                reason = RecipientSkipReason.MULTIPLE_TELEGRAM_IDENTITIES;
            }
            candidates.add(new Candidate(contact.getId(), contact.getName(), contact.getCompanyName(),
                    identities.size() == 1 ? identities.get(0) : null, reason));
        }
        return candidates;
    }

    private Set<String> contactsWithChat(String tenantId, String channelId, List<SegmentContact> contacts) {
        List<String> ids = contacts.stream().map(SegmentContact::getId).distinct().toList();
        Set<String> result = new HashSet<>();
        for (int start = 0; start < ids.size(); start += LOOKUP_CHUNK) {
            List<String> chunk = ids.subList(start, Math.min(ids.size(), start + LOOKUP_CHUNK));
            result.addAll(conversationRepository.findContactIdsWithConversationOnChannel(tenantId, channelId, chunk));
        }
        return result;
    }
}
