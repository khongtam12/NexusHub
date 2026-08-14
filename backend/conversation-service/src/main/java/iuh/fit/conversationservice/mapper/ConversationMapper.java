package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.model.Conversation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ConversationMapper {
    @Mapping(source = "inbox.id", target = "inboxId")
    @Mapping(source = "inbox.name", target = "inboxName")
    ConversationListResponse toConversationListResponse(Conversation conversation);

    @Mapping(source = "inbox.id", target = "inboxId")
    @Mapping(source = "inbox.name", target = "inboxName")
    ConversationDetailResponse toConversationDetailResponse(Conversation conversation);
}
