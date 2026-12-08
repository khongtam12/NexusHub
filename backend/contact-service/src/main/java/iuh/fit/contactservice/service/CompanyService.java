package iuh.fit.contactservice.service;

import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.AssignTagRequest;
import iuh.fit.contactservice.dto.request.BatchTagAssignmentRequest;
import iuh.fit.contactservice.dto.request.CreateCompanyRequest;
import iuh.fit.contactservice.dto.request.UpdateCompanyRequest;
import iuh.fit.contactservice.dto.response.CompanyResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.mapper.CompanyMapper;
import iuh.fit.contactservice.model.Company;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.CompanySpecifications;
import iuh.fit.contactservice.repository.ContactRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class CompanyService {
    private final CompanyRepository companyRepository;
    private final ContactRepository contactRepository;
    private final CompanyMapper companyMapper;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final AttributeValueService attributeValueService;

    public CompanyService(CompanyRepository companyRepository, ContactRepository contactRepository,
            CompanyMapper companyMapper, TaxonomyServiceClient taxonomyServiceClient,
            AttributeValueService attributeValueService) {
        this.companyRepository = companyRepository;
        this.contactRepository = contactRepository;
        this.companyMapper = companyMapper;
        this.taxonomyServiceClient = taxonomyServiceClient;
        this.attributeValueService = attributeValueService;
    }

    @Transactional
    public CompanyResponse createCompany(String tenantId, CreateCompanyRequest request) {
        Company company = Company.builder()
                .tenantId(tenantId)
                .name(request.getName())
                .website(request.getWebsite())
                .industry(request.getIndustry())
                .size(request.getSize())
                .build();
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional(readOnly = true)
    public Page<CompanyResponse> searchCompanies(String tenantId, String q, Integer createdWithinDays, Pageable pageable) {
        String normalizedQuery = (q == null || q.isBlank()) ? null : q.trim();
        Page<Company> page = companyRepository.findAll(
                CompanySpecifications.matching(tenantId, normalizedQuery, createdWithinDays), pageable);
        List<String> companyIds = page.getContent().stream().map(Company::getId).toList();
        Map<String, List<TagResponse>> tagsByCompany = loadTagsFor(tenantId, companyIds);
        Map<String, Long> countByCompany = loadContactCountsFor(companyIds);
        return page.map(company -> {
            CompanyResponse response = companyMapper.toCompanyResponse(company);
            response.setTags(tagsByCompany.getOrDefault(company.getId(), List.of()));
            response.setContactCount(countByCompany.getOrDefault(company.getId(), 0L));
            return response;
        });
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyById(String tenantId, String id) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) {
            return null;
        }
        CompanyResponse response = companyMapper.toCompanyResponse(company);
        response.setTags(loadTagsFor(tenantId, List.of(id)).getOrDefault(id, List.of()));
        response.setContactCount(loadContactCountsFor(List.of(id)).getOrDefault(id, 0L));
        return response;
    }

    private Map<String, List<TagResponse>> loadTagsFor(String tenantId, List<String> companyIds) {
        if (companyIds.isEmpty()) {
            return Map.of();
        }
        BatchTagAssignmentRequest request = BatchTagAssignmentRequest.builder()
                .tenantId(tenantId).entityType("COMPANY").entityIds(companyIds).build();
        return taxonomyServiceClient.getTagsForEntities(request);
    }

    private Map<String, Long> loadContactCountsFor(List<String> companyIds) {
        if (companyIds.isEmpty()) {
            return Map.of();
        }
        return contactRepository.countByCompanyIdIn(companyIds).stream()
                .collect(Collectors.toMap(
                        ContactRepository.CompanyContactCount::getCompanyId,
                        ContactRepository.CompanyContactCount::getCount));
    }

    @Transactional
    public CompanyResponse updateCompany(String tenantId, String id, UpdateCompanyRequest request) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) {
            return null;
        }
        if (request.getName() != null) {
            company.setName(request.getName());
        }
        if (request.getWebsite() != null) {
            company.setWebsite(request.getWebsite());
        }
        if (request.getIndustry() != null) {
            company.setIndustry(request.getIndustry());
        }
        if (request.getSize() != null) {
            company.setSize(request.getSize());
        }
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public boolean deleteCompany(String tenantId, String id) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) {
            return false;
        }
        companyRepository.delete(company);
        return true;
    }

    @Transactional
    public CompanyResponse updateCompanyAttributes(String tenantId, String id, Map<String, Object> incoming) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, id);
        if (company == null) {
            return null;
        }
        if (incoming == null || incoming.isEmpty()) {
            return companyMapper.toCompanyResponse(company);
        }

        Map<String, Object> current = company.getCustomAttributes();
        if (current == null) {
            current = new HashMap<>();
            company.setCustomAttributes(current);
        }
        attributeValueService.applyUpdates(tenantId, "COMPANY", current, incoming);
        return companyMapper.toCompanyResponse(companyRepository.save(company));
    }

    @Transactional
    public TagResponse assignTag(String companyId, String tenantId, String tagId, String createdBy) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) {
            return null;
        }
        AssignTagRequest request = AssignTagRequest.builder()
                .entityType("COMPANY")
                .entityId(companyId)
                .createdBy(createdBy)
                .build();
        return taxonomyServiceClient.assignTag(tagId, tenantId, request);
    }

    @Transactional
    public boolean unassignTag(String companyId, String tenantId, String tagId) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) {
            return false;
        }
        taxonomyServiceClient.unassignTag(tagId, companyId, tenantId, "COMPANY");
        return true;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTags(String companyId, String tenantId) {
        Company company = companyRepository.findByTenantIdAndId(tenantId, companyId);
        if (company == null) {
            return null;
        }
        return taxonomyServiceClient.listTagsForEntity(tenantId, "COMPANY", companyId);
    }
}
