package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.MailboxResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "notification-service-client", url = "${notification.service.base-url}")

public interface NotificationClient {
    @GetMapping("/api/v1/mailboxes/mailbox/{mailboxConnectionId}")
    MailboxResponse getMailboxById(@PathVariable("mailboxConnectionId") String mailboxConnectionId,
                                   @RequestParam String tenantId);

    @GetMapping("/api/v1/mailboxes/mailbox")
    MailboxResponse getMailboxConnections(@RequestParam String tenantId,
                                         @RequestParam    String channelId,
                                         @RequestParam   String mailboxEmail);

}
