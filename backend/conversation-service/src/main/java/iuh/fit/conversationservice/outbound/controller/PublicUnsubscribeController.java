package iuh.fit.conversationservice.outbound.controller;

import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.outbound.dto.UnsubscribeInfoResponse;
import iuh.fit.conversationservice.outbound.service.CampaignUnsubscribeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/public/outbound/unsubscribe")
@RequiredArgsConstructor
public class PublicUnsubscribeController {

    private final CampaignUnsubscribeService unsubscribeService;

    @GetMapping("/{token}")
    public ApiResponse<UnsubscribeInfoResponse> info(@PathVariable String token) {
        return ApiResponse.success(unsubscribeService.info(token));
    }

    @PostMapping("/{token}")
    public ApiResponse<UnsubscribeInfoResponse> unsubscribe(@PathVariable String token) {
        return ApiResponse.success(unsubscribeService.unsubscribe(token));
    }
}
