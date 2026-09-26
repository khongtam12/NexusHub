package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.OtpPurpose;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Cùng lý do với AdminAuditActionConverter: không để Hibernate sinh CHECK constraint theo enum. */
@Converter
public class OtpPurposeConverter implements AttributeConverter<OtpPurpose, String> {

    @Override
    public String convertToDatabaseColumn(OtpPurpose attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public OtpPurpose convertToEntityAttribute(String dbData) {
        return dbData == null ? null : OtpPurpose.valueOf(dbData);
    }
}
