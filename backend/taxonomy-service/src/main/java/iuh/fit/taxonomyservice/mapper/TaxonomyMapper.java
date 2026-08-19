package iuh.fit.taxonomyservice.mapper;

import iuh.fit.taxonomyservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.taxonomyservice.dto.response.TagResponse;
import iuh.fit.taxonomyservice.model.AttributeDefinition;
import iuh.fit.taxonomyservice.model.TagDefinition;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TaxonomyMapper {
    TagResponse toTagResponse(TagDefinition tagDefinition);

    AttributeDefinitionResponse toAttributeDefinitionResponse(AttributeDefinition attributeDefinition);
}
