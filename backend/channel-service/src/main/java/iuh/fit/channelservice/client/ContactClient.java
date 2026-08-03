package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.cloud.openfeign.FeignClient;

@FeignClient(name = "contact-service", url = "${contact.service.base-url}")
public interface ContactClient {

    @PostMapping("/api/v1/contacts/public/guest")
    String getOrCreateGuestContact(@RequestBody CreateGuestContactRequest request);
}
