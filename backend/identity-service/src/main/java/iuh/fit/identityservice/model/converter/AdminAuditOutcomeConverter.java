package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Lưu AdminAuditOutcome dưới dạng chuỗi mà KHÔNG để Hibernate sinh CHECK constraint liệt kê
 * các giá trị enum — xem AdminAuditActionConverter để biết đầy đủ lý do.
 *
 * Tập giá trị hiện tại (SUCCESS/DENIED/FAILED) ít khả năng mở rộng hơn AdminAuditAction,
 * nhưng để lại @Enumerated ở đúng một cột của cùng một bảng thì cái bẫy vẫn còn nguyên và
 * lần sau sẽ lại vỡ đúng ở bước ghi audit. Cả bảng admin_audit_logs dùng chung một cách
 * ánh xạ enum.
 */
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
