package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.AdminAuditAction;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Lưu AdminAuditAction dưới dạng chuỗi mà KHÔNG để Hibernate sinh CHECK constraint liệt kê
 * các giá trị enum.
 *
 * Lý do: toàn bộ service chạy ddl-auto=update, mà update không bao giờ sửa constraint đã
 * tồn tại. Với @Enumerated(STRING), mỗi lần thêm một hành động audit mới là mọi INSERT trên
 * database cũ sẽ vỡ vì giá trị mới không nằm trong constraint sinh ra từ lần tạo bảng đầu.
 * Danh sách hành động audit chắc chắn còn dài thêm (impersonate, quản lý tenant, quota...)
 * nên không thể để cái bẫy này lại.
 */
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
