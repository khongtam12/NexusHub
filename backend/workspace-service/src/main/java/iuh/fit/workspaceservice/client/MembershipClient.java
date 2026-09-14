package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "membershipClient", url = "${membership.service.base-url:http://localhost:8083}")
public interface MembershipClient {

    @PostMapping("/api/v1/member")
    TenantMemberResponse createTenantMember(@RequestBody CreateTenantMemberRequest request);

    @org.springframework.web.bind.annotation.GetMapping("/api/v1/member/user/{userId}")
    java.util.List<TenantMemberResponse> getMembershipsByUserId(@PathVariable("userId") String userId);
}
