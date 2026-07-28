package iuh.fit.contactservice.mapper;

import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.model.Contact;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ContactMapper {
    ContactResponse toContactResponse(Contact contact);
}
