package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.dto.response.TenantInboxResponse;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.TeamInbox;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TenantInboxMapper {
    TenantInboxResponse toTenantInboxResponse(TeamInbox teamInbox);

}
