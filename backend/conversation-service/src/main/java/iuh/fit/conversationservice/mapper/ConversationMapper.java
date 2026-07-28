package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.model.Conversation;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ConversationMapper {
    ConversationListResponse toConversationListResponse(Conversation conversation);

    ConversationDetailResponse toConversationDetailResponse(Conversation conversation);
}
