package iuh.fit.contactservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.response.CompanyResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.mapper.CompanyMapper;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.Company;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.Segment;
import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.model.SegmentRule;
import iuh.fit.contactservice.repository.ContactRepository;
import iuh.fit.contactservice.repository.SegmentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Segment rows must carry the same tags/people count as the regular lists. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SegmentServiceResultsTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String SEGMENT_ID = "segment-1";

    @Mock
    private SegmentRepository segmentRepository;
    @Mock
    private TaxonomyServiceClient taxonomyServiceClient;
    @Mock
    private ContactMapper contactMapper;
    @Mock
    private CompanyMapper companyMapper;
    @Mock
    private ContactRepository contactRepository;
    @Mock
    private EntityManager entityManager;

    private SegmentService segmentService;
    private final TagResponse vip = TagResponse.builder().id("tag-1").name("VIP").build();

    @BeforeEach
    void setUp() {
        segmentService = new SegmentService(segmentRepository, taxonomyServiceClient, new ObjectMapper(),
                contactMapper, companyMapper, contactRepository);
        ReflectionTestUtils.setField(segmentService, "entityManager", entityManager);
    }

    private void segmentReturns(SegmentEntityType entityType, Object row) {
        SegmentRule rule = new SegmentRule();
        rule.setOperator("AND");
        rule.setConditions(List.of());
        when(segmentRepository.findByTenantIdAndId(TENANT_ID, SEGMENT_ID)).thenReturn(
                Segment.builder().id(SEGMENT_ID).tenantId(TENANT_ID).entityType(entityType).rule(rule).build());

        Query dataQuery = mock(Query.class);
        when(dataQuery.getResultList()).thenReturn(List.of(row));
        Query countQuery = mock(Query.class);
        when(countQuery.getSingleResult()).thenReturn(1L);
        when(entityManager.createNativeQuery(anyString(), any(Class.class))).thenReturn(dataQuery);
        when(entityManager.createNativeQuery(anyString())).thenReturn(countQuery);
    }

    @Test
    void contactRowsCarryTheirTags() {
        Contact contact = Contact.builder().id("c-1").tenantId(TENANT_ID).build();
        segmentReturns(SegmentEntityType.CONTACT, contact);
        when(contactMapper.toContactResponse(contact)).thenReturn(ContactResponse.builder().id("c-1").build());
        when(taxonomyServiceClient.getTagsForEntities(any())).thenReturn(Map.of("c-1", List.of(vip)));

        Page<Object> page = segmentService.evaluateSegment(TENANT_ID, SEGMENT_ID, PageRequest.of(0, 20));

        assertThat(((ContactResponse) page.getContent().get(0)).getTags()).containsExactly(vip);
    }

    @Test
    void contactRowsStillLoadWhenTaxonomyIsDown() {
        Contact contact = Contact.builder().id("c-1").tenantId(TENANT_ID).build();
        segmentReturns(SegmentEntityType.CONTACT, contact);
        when(contactMapper.toContactResponse(contact)).thenReturn(ContactResponse.builder().id("c-1").build());
        Request request = Request.create(Request.HttpMethod.POST, "/api/v1/tags/assignments/batch", Map.of(),
                null, StandardCharsets.UTF_8, null);
        when(taxonomyServiceClient.getTagsForEntities(any()))
                .thenThrow(new FeignException.ServiceUnavailable("down", request, null, null));

        Page<Object> page = segmentService.evaluateSegment(TENANT_ID, SEGMENT_ID, PageRequest.of(0, 20));

        assertThat(((ContactResponse) page.getContent().get(0)).getTags()).isEmpty();
    }

    @Test
    void companyRowsCarryTagsAndPeopleCount() {
        Company company = Company.builder().id("co-1").tenantId(TENANT_ID).build();
        segmentReturns(SegmentEntityType.COMPANY, company);
        when(companyMapper.toCompanyResponse(company)).thenReturn(CompanyResponse.builder().id("co-1").build());
        when(taxonomyServiceClient.getTagsForEntities(any())).thenReturn(Map.of("co-1", List.of(vip)));
        ContactRepository.CompanyContactCount count = mock(ContactRepository.CompanyContactCount.class);
        when(count.getCompanyId()).thenReturn("co-1");
        when(count.getCount()).thenReturn(4L);
        when(contactRepository.countByCompanyIdIn(eq(List.of("co-1")))).thenReturn(List.of(count));

        Page<Object> page = segmentService.evaluateSegment(TENANT_ID, SEGMENT_ID, PageRequest.of(0, 20));

        CompanyResponse response = (CompanyResponse) page.getContent().get(0);
        assertThat(response.getTags()).containsExactly(vip);
        assertThat(response.getContactCount()).isEqualTo(4L);
    }
}
