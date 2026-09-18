package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.EmailTemplateResponse;
import iuh.fit.conversationservice.model.EmailTemplate;
import org.mapstruct.Mapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

@Mapper(componentModel = "spring")
public interface EmailTemplateMapper {
    default EmailTemplateResponse toResponse(EmailTemplate entity) {
        if (entity == null) {
            return null;
        }

        return EmailTemplateResponse.builder()
                .id(entity.getId())
                .tenantId(entity.getTenantId())
                .name(entity.getName())
                .description(entity.getDescription())
                .templateType(entity.getTemplateType())
                .triggerContext(entity.getTriggerContext())
                .language(entity.getLanguage())
                .subject(entity.getSubject())
                .bodyHtml(entity.getBodyHtml())
                .bodyText(entity.getBodyText())
                .variablesSchema(
                        entity.getVariablesSchema() == null
                                ? null
                                : new LinkedHashMap<>(entity.getVariablesSchema())
                )
                .active(entity.getActive())
                .createdBy(entity.getCreatedBy())
                .updatedBy(entity.getUpdatedBy())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .attachments(
                        entity.getAttachments() == null
                                ? List.of()
                                : new ArrayList<>(entity.getAttachments())
                )
                .build();
    }
}
