package iuh.fit.membershipservice.model;


import lombok.Getter;

@Getter
public enum AccessLevel {
    ALL("Tất cả các quyền / Toàn bộ cuộc hội thoại"),
    SOME("Một số quyền tùy chỉnh"),
    NONE("Không có quyền truy cập"),
    OFF("Tắt tính năng"),
    INCLUDED_USAGE("Tính năng đi kèm trong gói"),
    UNLIMITED_USAGE("Sử dụng không giới hạn");

    private final String description;

    AccessLevel(String description) {
        this.description = description;
    }
}
