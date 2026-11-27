package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "membershipClient", url = "${membership.service.base-url:http://localhost:8083}")
public interface MembershipClient {

    @PostMapping("/api/v1/member")
    TenantMemberResponse createTenantMember(@RequestBody CreateTenantMemberRequest request);

    @GetMapping("/api/v1/member/user/{userId}")
    List<TenantMemberResponse> getMembershipsByUserId(@PathVariable("userId") String userId);

    @GetMapping("/api/v1/member/tenant/{tenantId}")
    List<AdminTenantMemberResponse> getTeammatesByTenant(@PathVariable("tenantId") String tenantId);

    @GetMapping("/api/v1/member/tenant/{tenantId}/user/{userId}/detail")
    MemberRoleResponse getMemberRole(@PathVariable("tenantId") String tenantId, @PathVariable("userId") String userId);

    @GetMapping("/api/v1/member/agent")
    String getAgentId(@RequestParam("userId") String userId, @RequestParam("tenantId") String tenantId);
}
