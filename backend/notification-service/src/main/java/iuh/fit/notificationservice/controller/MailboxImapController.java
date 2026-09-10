package iuh.fit.notificationservice.controller;

import iuh.fit.notificationservice.dto.request.ConnectImapMailboxRequest;
import iuh.fit.notificationservice.service.MailboxConnectService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/mailboxes/imap")
@RequiredArgsConstructor
public class MailboxImapController {

    private final MailboxConnectService mailboxConnectService;

    @PostMapping("/connect")
    public ResponseEntity<Void> connect(@RequestBody ConnectImapMailboxRequest request) {
        mailboxConnectService.connectImap(request);
        return ResponseEntity.ok().build();
    }
}
