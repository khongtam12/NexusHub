package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.service.billing.apipay.ApiPayWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/public/billing/webhooks/apipay")
@RequiredArgsConstructor
public class ApiPayWebhookController {
    private final ApiPayWebhookService webhookService;

    @PostMapping
    public ResponseEntity<Map<String, Boolean>> receive(
            @RequestHeader(value = "ApiPay-Signature", required = false) String signature,
            @RequestBody byte[] rawBody) {
        webhookService.handle(rawBody, signature);
        return ResponseEntity.ok(Map.of("received", true));
    }
}
