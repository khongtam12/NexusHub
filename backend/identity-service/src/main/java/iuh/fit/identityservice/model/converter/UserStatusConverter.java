package iuh.fit.identityservice.model.converter;

import iuh.fit.identityservice.model.enums.UserStatus;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Lưu UserStatus dưới dạng chuỗi mà KHÔNG để Hibernate sinh CHECK constraint — cùng lý do
 * ở AdminAuditActionConverter. UserStatus hiện có 3 giá trị nhưng vòng đời tài khoản chắc
 * chắn còn mở rộng (ví dụ trạng thái khoá tạm thời khác SUSPENDED), nên phòng trước.
 */
@Converter
public class UserStatusConverter implements AttributeConverter<UserStatus, String> {

    @Override
    public String convertToDatabaseColumn(UserStatus attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public UserStatus convertToEntityAttribute(String dbData) {
        return dbData == null ? null : UserStatus.valueOf(dbData);
    }
}
