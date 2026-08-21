package iuh.fit.contactservice.mapper;

import iuh.fit.contactservice.dto.response.CompanyResponse;
import iuh.fit.contactservice.model.Company;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CompanyMapper {
    CompanyResponse toCompanyResponse(Company company);
}
