package iuh.fit.conversationservice.listener;

import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import iuh.fit.conversationservice.dto.event.MessageCreatedEvent;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
public class RedisMessageSubscriber implements MessageListener {
    private final ConversationRepository conversationRepository;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule());

    @org.springframework.beans.factory.annotation.Value("${app.timezone:Asia/Ho_Chi_Minh}")
    private String appTimezone;

    public RedisMessageSubscriber(ConversationRepository conversationRepository) {
        this.conversationRepository = conversationRepository;
    }

    @Override
    public void onMessage(Message message, byte @Nullable [] pattern) {
        try {
            String body=new String(message.getBody());
            MessageCreatedEvent event=objectMapper.readValue(body, MessageCreatedEvent.class);
            log.info("Received Redis event for conversationId={}", event.getConversationId());
            // Tìm conversation và cập nhật lastMessage vào Postgres
            Conversation conv = conversationRepository.findById(event.getConversationId()).orElse(null);
            if (conv != null) {
                java.time.ZoneId zoneId = java.time.ZoneId.of(appTimezone);
                LocalDateTime localTime = event.getSentAt() != null
                        ? event.getSentAt().atZoneSameInstant(zoneId).toLocalDateTime()
                        : LocalDateTime.now(zoneId);
                conv.setLastMessageContent(event.getContent());
                conv.setLastMessageSentAt(localTime);
                conv.setLastMessageSenderType(event.getSenderType());
                conv.setUpdatedAt(LocalDateTime.now(zoneId));
                conv.setUnreadCount(0);
                conversationRepository.save(conv);
                log.info("Successfully updated lastMessage for conversationId={}", event.getConversationId());
            } else {
                log.warn("Conversation not found for conversationId={}", event.getConversationId());
            }
        } catch (Exception e) {
            log.error("Failed to process Redis message event", e);
        }

    }
}
