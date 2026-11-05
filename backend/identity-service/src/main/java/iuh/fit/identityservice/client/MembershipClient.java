package iuh.fit.identityservice.client;

import iuh.fit.identityservice.dto.response.WorkspaceMemberResponse;
import iuh.fit.identityservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.identityservice.dto.response.TenantMembershipResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@FeignClient(name = "membership-service", url = "${member.service.base-url:http://localhost:8083}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/agent")
    String getAgentByUserIdAndTenantId(@RequestParam("userId") String userId,
            @RequestParam("tenantId") String tenantId);

    @GetMapping("/api/v1/member/tenant/{tenantId}/user/{userId}/detail")
    Map<String, Object> getMemberDetail(@PathVariable("tenantId") String tenantId,
            @PathVariable("userId") String userId);

    @PostMapping("/api/v1/member")
    Optional<?> create(@RequestBody CreateTenantMemberRequest request);

    @GetMapping("/api/v1/member/tenant/{tenantId}")
    List<WorkspaceMemberResponse> getWorkspaceMembers(@PathVariable("tenantId") String tenantId,
            @RequestParam("limit") int limit);

    @GetMapping("/api/v1/member/user/{userId}")
    List<TenantMembershipResponse> getMembershipsByUserId(@PathVariable("userId") String userId);

    @GetMapping("api/v1/member/permissions/user")
    String getMemberPermissionsJson(
            @RequestParam String tenantId,
            @RequestParam String userId);
}
