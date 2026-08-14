package iuh.fit.membershipservice.dto.response;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateResponse {
    private String id;                // TenantMember ID
    private String tenantId;
    private String userId;
    private String agentId;           // Agent ID (usually userId or memberId)
    private String name;              // Tên hiển thị (VD: "Tám Khổng")
    private String email;             // Email (VD: "khongtam53@gmail.com")
    private String avatarUrl;         // Ảnh đại diện
    private MembershipRole role;      // OWNER, AGENT
    private MembershipStatus status;  // ACTIVE, SUSPENDED
    private SeatType seatType;        // FULL_SEAT, LITE_SEAT
    private String copilotAccess;     // "Unlimited", "Included", "Off"
    private String permissionSummary; // "Complete Access", "Limited Access"
    private List<String> teams;       // Danh sách Team đã tham gia
    private Boolean twoFactorEnabled; // Trạng thái 2FA (true/false)
    private String alias;             // Bí danh Alias
    private Map<String, Object> customPermissions; // Chi tiết custom permissions JSON
    private LocalDateTime joinedAt;
}
