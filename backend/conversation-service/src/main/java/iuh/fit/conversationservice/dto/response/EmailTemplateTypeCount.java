package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.EmailTemplateType;

public interface EmailTemplateTypeCount {
    EmailTemplateType getTemplateType();
    Long getCount();
}
