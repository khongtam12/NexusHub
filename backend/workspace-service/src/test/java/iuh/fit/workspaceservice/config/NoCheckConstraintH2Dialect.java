package iuh.fit.workspaceservice.config;

import org.hibernate.dialect.H2Dialect;

/**
 * Dialect H2 riêng cho test, tắt sinh CHECK constraint cho cột enum (qua
 * Dialect.supportsColumnCheck() = false — nút chặn duy nhất Hibernate 7 cung cấp, xem
 * Tenant.java).
 *
 * Lý do tồn tại file này: H2 2.4.240 có bug/giới hạn thật khi CHECK constraint trên cột enum
 * kết hợp với cơ chế savepoint mà @DataJpaTest dùng để rollback sau mỗi test — INSERT hợp lệ
 * (giá trị đúng nằm trong danh sách) vẫn bị từ chối với lỗi "Check constraint invalid", không
 * ổn định giữa các test method trong cùng class. Đã xác nhận bằng thực nghiệm trên Postgres
 * thật (không phải H2) rằng constraint hoạt động đúng và ổn định — đây thuần là hạn chế của
 * H2 khi chạy test, không phải lỗi thật. Chỉ dùng dialect này cho H2 test, KHÔNG đụng tới
 * PostgreSQLDialect ở production.
 */
public class NoCheckConstraintH2Dialect extends H2Dialect {

    @Override
    public boolean supportsColumnCheck() {
        return false;
    }
}
