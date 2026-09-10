package iuh.fit.notificationservice.controller;

import iuh.fit.notificationservice.dto.request.StartMailboxConnectRequest;
import iuh.fit.notificationservice.dto.response.StartMailboxConnectResponse;
import iuh.fit.notificationservice.exception.MailboxAlreadyConnectedException;
import iuh.fit.notificationservice.service.MailboxConnectService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/mailboxes/oauth")
@RequiredArgsConstructor
public class MailboxOAuthController {
    private  final MailboxConnectService mailboxConnectService;
    @Value("${app.frontend.url:http://localhost:3000}")
    private String frontendUrl;
    @PostMapping("/{provider}/start")
    public ResponseEntity<StartMailboxConnectResponse> start(
            @PathVariable String provider,
            @RequestBody StartMailboxConnectRequest request
    ) {
        return ResponseEntity.ok(mailboxConnectService.start(provider, request));
    }
    @GetMapping("/{provider}/callback")
    public ResponseEntity<Void> callback(
            @PathVariable String provider,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error
    ) {
        String targetUrl =
                frontendUrl + "/dashboard/settings?tab=email";

        if (error != null && !error.isBlank()) {
            return redirectError(
                    targetUrl,
                    provider,
                    "Google/Microsoft has denied access."
            );
        }

        try {
            mailboxConnectService.handleCallback(
                    provider,
                    code,
                    state
            );

            URI redirect = URI.create(
                    targetUrl
                            + "&oauth=success"
                            + "&provider="
                            + provider
            );

            return ResponseEntity
                    .status(302)
                    .location(redirect)
                    .build();

        } catch (MailboxAlreadyConnectedException ex) {
            return redirectError(
                    targetUrl,
                    provider,
                    ex.getMessage()
            );

        } catch (Exception ex) {
            return redirectError(
                    targetUrl,
                    provider,
                    "Cannot connect to the mailbox. Please try again."
            );
        }
    }

    private ResponseEntity<Void> redirectError(
            String targetUrl,
            String provider,
            String message
    ) {
        String redirectUrl =
                targetUrl
                        + "&oauth=error"
                        + "&provider=" + provider
                        + "&message="
                        + URLEncoder.encode(
                        message,
                        StandardCharsets.UTF_8
                );

        return ResponseEntity
                .status(302)
                .location(URI.create(redirectUrl))
                .build();
    }
    @PostMapping("/{mailboxId}/disconnect")
    public ResponseEntity<Void> disconnect(@PathVariable String mailboxId) {
        mailboxConnectService.disconnect(mailboxId);
        return ResponseEntity.ok().build();
    }
}
