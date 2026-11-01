package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.RevokeReason;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class RevokeReasonConverter implements AttributeConverter<RevokeReason, String> {

    @Override
    public String convertToDatabaseColumn(RevokeReason attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public RevokeReason convertToEntityAttribute(String dbData) {
        return dbData == null ? null : RevokeReason.valueOf(dbData);
    }
}
