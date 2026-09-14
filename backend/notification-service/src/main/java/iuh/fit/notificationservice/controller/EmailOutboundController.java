package iuh.fit.notificationservice.controller;

import iuh.fit.notificationservice.dto.response.MailboxResponse;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.email.dto.SendTestEmailRequest;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.service.EmailOutboundService;
import iuh.fit.notificationservice.service.MailboxConnectService;
import iuh.fit.notificationservice.service.MailboxOwnershipGuard;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/mailboxes")
@AllArgsConstructor
public class EmailOutboundController {
    private final EmailOutboundService service;
    private final MailboxOwnershipGuard mailboxOwnershipGuard;
    @PostMapping("/send-test")
    public ResponseEntity<?> sendTest(
            @Valid @RequestBody
            SendTestEmailRequest request
    ) {
        SendEmailResult result =
                service.send(request);

        if (!result.isSuccess()) {
            return ResponseEntity.badRequest().body(result);
        }

        return ResponseEntity.ok(result);
    }
    @GetMapping("/mailbox")
    public ResponseEntity<MailboxResponse> getMailboxConnections(@RequestParam  String tenantId,
                                                                 @RequestParam    String channelId,
                                                                 @RequestParam   String mailboxEmail) {
        return ResponseEntity.ok(mailboxOwnershipGuard.findMailBoxByTenantIdAndChannelIdAndMail(tenantId,channelId,mailboxEmail));

    }

    @GetMapping("/mailbox/{mailboxConnectionId}")
    public ResponseEntity<MailboxResponse> getMailboxById(
            @PathVariable String mailboxConnectionId,
            @RequestParam String tenantId
    ) {
        return ResponseEntity.ok(
                mailboxOwnershipGuard.findMailboxById(tenantId, mailboxConnectionId)
        );
    }

}
