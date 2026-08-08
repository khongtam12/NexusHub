package iuh.fit.contactservice.mapper;

import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactChannel;
import iuh.fit.contactservice.model.ContactNote;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ContactMapper {
    ContactResponse toContactResponse(Contact contact);

    ContactChannelResponse toContactChannelResponse(ContactChannel contactChannel);

    ContactNoteResponse toContactNoteResponse(ContactNote contactNote);
}
