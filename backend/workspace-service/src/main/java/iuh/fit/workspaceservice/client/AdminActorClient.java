package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.ActorResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(
        name = "identity-service-internal-actor",
        url = "${identity.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface AdminActorClient {

    @GetMapping("/internal/admin/actors/{userId}")
    ApiResponse<ActorResponse> getActor(@PathVariable("userId") String userId);
}
