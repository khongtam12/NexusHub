package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.response.ContactChannelResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.cloud.openfeign.FeignClient;

import java.util.List;

@FeignClient(name = "contact-service", url = "${contact.service.base-url}")
public interface ContactClient {

    @PostMapping("/api/v1/contacts/public/guest")
    String getOrCreateGuestContact(@RequestBody CreateGuestContactRequest request);

    /** Lấy định danh của contact trên từng kênh (chat id Telegram, PSID...). */
    @GetMapping("/api/v1/contacts/{id}/channels")
    List<ContactChannelResponse> getContactChannels(@PathVariable("id") String contactId,
            @RequestHeader("X-Tenant-Id") String tenantId);
}
