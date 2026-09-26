package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.ActorResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Gọi GET /internal/admin/actors/{userId} ở identity-service — nguồn sự thật duy nhất cho
 * danh tính/vai trò actor admin. TenantAdminAuthenticationFilter chỉ verify chữ ký/hạn JWT tại
 * chỗ rồi tra actor thật qua đây, không tin systemRole trong claim (token cũ có thể mang vai
 * trò đã bị thu hồi).
 */
@FeignClient(
        name = "identity-service-internal-actor",
        url = "${identity.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface AdminActorClient {

    @GetMapping("/internal/admin/actors/{userId}")
    ApiResponse<ActorResponse> getActor(@PathVariable("userId") String userId);
}
