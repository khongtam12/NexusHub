package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.TeammateClientResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

@FeignClient(name = "membership-service", url = "${membership.service.base-url:http://localhost:8083}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/tenant/{tenantId}")
    List<TeammateClientResponse> getTeammatesByTenant(@PathVariable("tenantId") String tenantId,
                                                      @RequestParam(value = "query", required = false) String query
                                                      );
    @GetMapping("/api/v1/member/permissions/user")
    String getMemberPermissionsJson(@RequestParam("tenantId") String tenantId,
                                    @RequestParam("userId") String userId);

    @GetMapping("/api/v1/member/tenant/{tenantId}/user/{userId}/detail")
    Map<String, Object> getMemberDetail(
            @PathVariable("tenantId") String tenantId,
            @PathVariable("userId") String userId
    );


}
