package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.SystemRole;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class SystemRoleConverter implements AttributeConverter<SystemRole, String> {

    @Override
    public String convertToDatabaseColumn(SystemRole attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public SystemRole convertToEntityAttribute(String dbData) {
        return dbData == null ? null : SystemRole.valueOf(dbData);
    }
}
