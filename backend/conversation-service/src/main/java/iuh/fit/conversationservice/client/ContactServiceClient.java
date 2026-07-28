package iuh.fit.conversationservice.client;

import iuh.fit.conversationservice.dto.response.ContactResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@FeignClient(name = "spring", url = "${contact.service.base-url}")
public interface ContactServiceClient {

    @PostMapping("/api/v1/contacts/batch")
    List<ContactResponse> fetchContactsByIds(@RequestBody List<String> contactIds);

    default Map<String, ContactResponse> getContactsByIds(Collection<String> contactIds) {
        if (contactIds == null || contactIds.isEmpty()) {
            return Map.of();
        }

        List<ContactResponse> contacts = fetchContactsByIds(contactIds.stream().toList());
        if (contacts == null || contacts.isEmpty()) {
            return Map.of();
        }

        return contacts.stream()
                .filter(Objects::nonNull)
                .filter(contact -> contact.getId() != null)
                .collect(Collectors.toMap(ContactResponse::getId, contact -> contact, (left, right) -> left));
    }
}
