package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.SystemRole;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Lưu SystemRole dưới dạng chuỗi mà KHÔNG để Hibernate sinh CHECK constraint liệt kê các
 * giá trị enum — xem AdminAuditActionConverter để biết đầy đủ lý do (ddl-auto=update không
 * bao giờ sửa constraint đã tồn tại, nên thêm giá trị enum mới sẽ làm vỡ INSERT trên
 * database cũ).
 *
 * Dùng chung cho MỌI cột chứa SystemRole (users.system_role, admin_audit_logs.actor_role)
 * vì cả hai cột đều tham chiếu đúng một enum — mở rộng enum này (ví dụ thêm vai trò admin
 * chi tiết hơn ở P4) sẽ ảnh hưởng đồng thời cả hai cột.
 */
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
