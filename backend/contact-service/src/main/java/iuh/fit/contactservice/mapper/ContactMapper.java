package iuh.fit.contactservice.mapper;

import iuh.fit.contactservice.dto.response.ContactChannelResponse;
import iuh.fit.contactservice.dto.response.ContactNoteResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactChannel;
import iuh.fit.contactservice.model.ContactNote;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ContactMapper {
    @Mapping(target = "companyId", source = "company.id")
    @Mapping(target = "companyName", source = "company.name")
    ContactResponse toContactResponse(Contact contact);

    ContactChannelResponse toContactChannelResponse(ContactChannel contactChannel);

    ContactNoteResponse toContactNoteResponse(ContactNote contactNote);
}
