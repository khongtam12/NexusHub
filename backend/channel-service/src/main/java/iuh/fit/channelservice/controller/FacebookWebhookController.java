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

    private static final int MAX_BODY_BYTES = 64 * 1024;

    private final FacebookService facebookService;
    private final WebhookRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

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
        return receiveEventInternal(null, signature, request);
    }

    @PostMapping("/webhook/{channelId}")
    public ResponseEntity<Void> receiveEvent(
            @PathVariable String channelId,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            HttpServletRequest request) {
        return receiveEventInternal(channelId, signature, request);
    }

    private ResponseEntity<Void> receiveEventInternal(String channelId, String signature, HttpServletRequest request) {
        if (request.getContentLength() > MAX_BODY_BYTES) {
            log.warn("Rejected oversized Facebook webhook body for channelId={}: {} bytes",
                    channelId, request.getContentLength());
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        String rawBody;
        try {
            rawBody = readBody(request);
        } catch (Exception ex) {
            log.warn("Could not read Facebook webhook body for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        log.info("Facebook webhook event received channelId={} signaturePresent={} bodySize={}",
                channelId, signature != null && !signature.isBlank(), rawBody.length());

        try {
            boolean validSignature = channelId == null
                    ? facebookService.validateAppSignature(rawBody, signature)
                    : facebookService.validateSignature(channelId, rawBody, signature);
            if (!validSignature) {
                log.warn("Rejected Facebook webhook with invalid signature for channelId={}", channelId);
                return ResponseEntity.ok().build();
            }
        } catch (Exception ex) {
            log.warn("Could not validate Facebook webhook signature for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        if (!rateLimiter.tryAcquire("facebook:" + channelId)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }

        FacebookWebhookPayload payload;
        try {
            payload = objectMapper.readValue(rawBody, FacebookWebhookPayload.class);
        } catch (Exception ex) {
            log.warn("Could not parse Facebook webhook body for channelId={}: {}", channelId, ex.getMessage());
            return ResponseEntity.ok().build();
        }

        try {
            if (channelId == null) {
                facebookService.handleAppInbound(payload);
            } else {
                facebookService.handleInbound(channelId, payload);
            }
        } catch (Exception ex) {
            log.error("Facebook webhook processing failed for channelId={}: {}", channelId, ex.getMessage(), ex);
            if (channelId != null) {
                facebookService.recordInboundFailure(channelId, ex.getMessage());
            }
            if (FailureClassifier.isTransientFailure(ex)) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
        }
        return ResponseEntity.ok().build();
    }

    private String readBody(HttpServletRequest request) throws IOException {
        try (InputStream in = request.getInputStream()) {
            byte[] body = in.readNBytes(MAX_BODY_BYTES);
            if (in.read() != -1) {
                throw new IOException("Body exceeds " + MAX_BODY_BYTES + " bytes");
            }
            return new String(body, StandardCharsets.UTF_8);
        }
    }
}
