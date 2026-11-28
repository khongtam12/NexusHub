package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.service.InstagramService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/public/instagram")
@RequiredArgsConstructor
@Slf4j
public class InstagramWebhookController {

    private final InstagramService instagramService;

    @GetMapping("/webhook")
    public ResponseEntity<String> verifyAppChallenge(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String verifyToken,
            @RequestParam("hub.challenge") String challenge) {
        try {
            log.info("Instagram webhook verify request received mode={} challengePresent={}",
                    mode, challenge != null && !challenge.isBlank());
            return ResponseEntity.ok(instagramService.verifyAppWebhookChallenge(mode, verifyToken, challenge));
        } catch (Exception ex) {
            log.warn("Rejected Instagram webhook challenge: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> receiveAppEvent(
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            HttpServletRequest request) {
        return instagramService.receiveWebhookEvent(signature, request);
    }
}

