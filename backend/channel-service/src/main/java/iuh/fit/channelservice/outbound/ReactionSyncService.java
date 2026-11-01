package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.util.ChannelMessageIds;
import iuh.fit.channelservice.util.FailureClassifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReactionSyncService {

    private final MessageClient messageClient;

    public void sync(TenantChannel channel, ChatChannelSender sender, String recipientId, String messageId,
            String customerContactId) {
        try {
            Map<String, Object> message = extractDataMap(messageClient.getMessageById(messageId));
            String platformKey = sender.platformKey() != null ? sender.platformKey()
                    : ChannelMessageIds.platformKeyOf(channel.getChannelType());
            Optional<String> platformRef = ChannelMessageIds.parse(platformKey, channel.getId(),
                    stringValue(message.get("channel_message_id")));
            if (platformRef.isEmpty()) {
                log.debug("Bỏ qua đồng bộ cảm xúc vì tin {} chưa có id trên {}", messageId, sender.displayName());
                return;
            }
            String desired = desiredReaction(message.get("reactions"), customerContactId, sender);
            sender.setReaction(channel, recipientId, platformRef.get(), desired);
            log.info("Đã đồng bộ cảm xúc ra {} messageId={} emoji={}", sender.displayName(), messageId, desired);
        } catch (RuntimeException ex) {
            if (FailureClassifier.isPermanentFailure(ex)) {
                log.warn("Không đồng bộ được cảm xúc ra {} messageId={}, bỏ qua: {}",
                        sender.displayName(), messageId, ex.getMessage());
                return;
            }
            throw ex;
        }
    }

    static String desiredReaction(Object reactions, String customerContactId, ChatChannelSender sender) {
        if (!(reactions instanceof List<?> list)) {
            return null;
        }
        List<AgentReaction> candidates = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof Map<?, ?> item)) {
                continue;
            }
            String userId = stringValue(item.get("user_id"));
            String emoji = stringValue(item.get("emoji"));
            if (emoji == null || emoji.isBlank() || userId == null || userId.equals(customerContactId)) {
                continue;
            }
            candidates.add(new AgentReaction(emoji, instantOf(item.get("created_at")), i));
        }
        candidates.sort(Comparator.comparing(AgentReaction::createdAt, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparingInt(AgentReaction::position)
                .reversed());
        for (AgentReaction candidate : candidates) {
            String normalized = sender.normalizeReaction(candidate.emoji());
            if (normalized != null) {
                return normalized;
            }
        }
        return null;
    }

    private static Instant instantOf(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(value));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractDataMap(Map<String, Object> response) {
        if (response == null) {
            return Map.of();
        }
        Object data = response.get("data");
        if (data instanceof Map<?, ?> dataMap) {
            return (Map<String, Object>) dataMap;
        }
        return response;
    }

    private static String stringValue(Object value) {
        return value != null ? String.valueOf(value) : null;
    }

    private record AgentReaction(String emoji, Instant createdAt, int position) {
    }
}
