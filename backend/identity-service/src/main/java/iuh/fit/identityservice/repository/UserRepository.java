package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.util.EmailNormalizer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User,String>, JpaSpecificationExecutor<User> {

    /**
     * Điểm tra cứu duy nhất theo email: không phân biệt hoa/thường. So khớp trên lower(u.email) phía
     * cơ sở dữ liệu (không so chuỗi đã chuẩn hoá với cột) để tài khoản cũ còn lưu chữ hoa vẫn tìm được.
     * Nếu tồn tại hai bản ghi chỉ khác kiểu chữ thì ném lỗi thay vì chọn nhầm một tài khoản.
     */
    default Optional<User> findUserByEmail(String email) {
        String normalized = EmailNormalizer.normalize(email);
        return normalized == null ? Optional.empty() : findByNormalizedEmail(normalized);
    }

    @Query("select u from User u where lower(u.email) = :email")
    Optional<User> findByNormalizedEmail(@Param("email") String email);

    Optional<User> findByGoogleId(String googleId);

    long countBySystemRoleAndStatus(SystemRole systemRole, UserStatus status);

    long countByStatus(UserStatus status);

    long countBySystemRole(SystemRole systemRole);

    long countByCreatedAtAfter(LocalDateTime from);
}
