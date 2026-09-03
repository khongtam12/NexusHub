package iuh.fit.knowledgeservice.client;

import iuh.fit.knowledgeservice.dto.response.TeammateClientResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "membership", url = "${membership.service.base-url}")
public interface MembershipClient {

    @GetMapping("/api/v1/member/tenant/{tenantId}")
    List<TeammateClientResponse> getTeammatesByTenant(@PathVariable("tenantId") String tenantId,
            @RequestParam("limit") int limit);
}
