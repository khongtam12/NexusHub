package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.dto.response.TeammateClientResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P9/D27 -- quy đổi authorId
// (id thô, không gian identity-service) sang tên hiển thị cho trang Help
// Center CÔNG KHAI. Phải làm ở backend: trang public không đăng nhập nên
// không gọi được membershipService.getTeammates() như hook
// use-teammate-names.ts của dashboard.
//
// Cùng khuôn Feign đã dùng ở TaxonomyServiceClient (và
// conversation-service/client/MembershipClient.java gọi đúng endpoint này).
//
// `limit` PHẢI truyền tường minh -- MemberController.java mặc định
// limit=10, không truyền thì workspace lớn hơn 10 người sẽ mất tên tác giả
// một cách âm thầm (đúng cái bẫy đã ghi trong use-teammate-names.ts).
@FeignClient(name = "membership", url = "${membership.service.base-url}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/tenant/{tenantId}")
    List<TeammateClientResponse> getTeammatesByTenant(@PathVariable("tenantId") String tenantId,
            @RequestParam("limit") int limit);
}
