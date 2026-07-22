package iuh.fit.membershipservice.client;

import iuh.fit.membershipservice.dto.response.UserResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "identityClient", url = "${identity.service.base-url}")
public interface IdentityClient {
    @GetMapping("/api/v1/auth/user")
    UserResponse findUserByEmail(@RequestParam("email") String email);

    @GetMapping("/api/v1/auth/user/{userId}")
    UserResponse findUserById(@PathVariable("userId") String userId);
}
