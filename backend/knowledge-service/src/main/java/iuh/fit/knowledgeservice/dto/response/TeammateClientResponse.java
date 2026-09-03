package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P9 -- hình dạng RÚT GỌN của
// TeammateResponse bên membership-service (bản đầy đủ còn role/status/
// permissions/teams...). Chỉ khai báo đúng 3 field cần dùng; field lạ trong
// JSON trả về bị bỏ qua (Spring Boot mặc định tắt FAIL_ON_UNKNOWN_PROPERTIES)
// -- cùng cách conversation-service/client/MembershipClient.java đang làm.
//
// CHÚ Ý: `email` CỐ Ý không có mặt ở đây. DTO này là nguồn cho đường ra route
// public không xác thực (D28); không khai báo thì không có cách nào rò rỉ.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateClientResponse {
    private String userId;
    private String name;
    private String avatarUrl;
}
