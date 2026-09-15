package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.EmailTemplateResponse;
import iuh.fit.conversationservice.model.EmailTemplate;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface EmailTemplateMapper {
    EmailTemplateResponse toResponse(EmailTemplate entity);
}
