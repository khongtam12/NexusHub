package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.facebook.FacebookWebhookPayload;
import iuh.fit.channelservice.service.FacebookService;
import iuh.fit.channelservice.service.WebhookRateLimiter;
import iuh.fit.channelservice.util.FailureClassifier;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/public/facebook")
@RequiredArgsConstructor
@Slf4j
public class FacebookWebhookController {


    private final FacebookService facebookService;


    @GetMapping("/webhook")
    public ResponseEntity<String> verifyAppChallenge(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String verifyToken,
            @RequestParam("hub.challenge") String challenge) {
        try {
            log.info("Facebook app webhook verify request received mode={} challengePresent={}",
                    mode, challenge != null && !challenge.isBlank());
            return ResponseEntity.ok(facebookService.verifyAppWebhookChallenge(mode, verifyToken, challenge));
        } catch (Exception ex) {
            log.warn("Rejected Facebook app webhook challenge: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @GetMapping("/webhook/{channelId}")
    public ResponseEntity<String> verifyChallenge(
            @PathVariable String channelId,
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String verifyToken,
            @RequestParam("hub.challenge") String challenge) {
        try {
            log.info("Facebook webhook verify request received channelId={} mode={} challengePresent={}",
                    channelId, mode, challenge != null && !challenge.isBlank());
            return ResponseEntity.ok(facebookService.verifyWebhookChallenge(channelId, mode, verifyToken, challenge));
        } catch (Exception ex) {
            log.warn("Rejected Facebook webhook challenge for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> receiveAppEvent(
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            HttpServletRequest request) {
        return facebookService.receiveEventInternal(null, signature, request);
    }

    @PostMapping("/webhook/{channelId}")
    public ResponseEntity<Void> receiveEvent(
            @PathVariable String channelId,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            HttpServletRequest request) {
        return facebookService.receiveEventInternal(channelId, signature, request);
    }


}
