package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class AdminAuditOutcomeConverter implements AttributeConverter<AdminAuditOutcome, String> {

    @Override
    public String convertToDatabaseColumn(AdminAuditOutcome attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public AdminAuditOutcome convertToEntityAttribute(String dbData) {
        return dbData == null ? null : AdminAuditOutcome.valueOf(dbData);
    }
}
