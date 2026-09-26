package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.AdminAuditAction;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class AdminAuditActionConverter implements AttributeConverter<AdminAuditAction, String> {

    @Override
    public String convertToDatabaseColumn(AdminAuditAction attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public AdminAuditAction convertToEntityAttribute(String dbData) {
        return dbData == null ? null : AdminAuditAction.valueOf(dbData);
    }
}
