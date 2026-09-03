package iuh.fit.conversationservice.dto.response;

import lombok.*;
import iuh.fit.conversationservice.model.ConversationMention;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MentionResponse {
    private String id;
    private String messageId;
    private String mentionedAgentId;
    private String mentionedByAgentId;
    private Boolean isRead;
    private LocalDateTime createdAt;
    private LocalDateTime readAt;
    private String preview;
    private Integer unreadMentionCount;
    private ConvSummary conversation;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ConvSummary {
        private String id;
        private String contactId;
        private String contactName;
        private String contactAvatar;
        private String channelType;
        private String lastMessageContent;
        private String status;
        private String inboxId;
        private String assignedAgentId;
        private Boolean isSpam;
    }


    public static MentionResponse from(ConversationMention m) {
        ConvSummary convSummary = null;
        if (m.getConversation() != null) {
            var conv = m.getConversation();
            convSummary = ConvSummary.builder()
                    .id(conv.getId())
                    .contactId(conv.getContactId())
                    .channelType(conv.getChannelType() != null ? conv.getChannelType() : null)
                    .lastMessageContent(conv.getLastMessageContent())
                    .status(conv.getStatus() != null ? conv.getStatus().name() : null)
                    .inboxId(conv.getInbox() != null ? conv.getInbox().getId() : null)
                    .assignedAgentId(conv.getAssignedAgentId())
                    .isSpam(conv.getIsSpam())
                    .build();
        }

        return MentionResponse.builder()
                .id(m.getId())
                .messageId(m.getMessageId())
                .mentionedAgentId(m.getMentionedAgentId())
                .mentionedByAgentId(m.getMentionedByAgentId())
                .preview(m.getPreview())
                .isRead(m.getIsRead())
                .createdAt(m.getCreatedAt())
                .readAt(m.getReadAt())
                .conversation(convSummary)
                .build();
    }
}
