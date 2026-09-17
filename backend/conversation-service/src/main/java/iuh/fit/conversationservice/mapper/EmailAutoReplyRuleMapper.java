package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.EmailAutoReplyRuleResponse;
import iuh.fit.conversationservice.model.EmailAutoReplyRule;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface EmailAutoReplyRuleMapper {

    @Mapping(source = "template.id", target = "templateId")
    @Mapping(source = "template.name", target = "templateName")
    @Mapping(source = "inbox.id", target = "inboxId")
    @Mapping(source = "inbox.name", target = "inboxName")
    EmailAutoReplyRuleResponse toResponse(EmailAutoReplyRule rule);
}
