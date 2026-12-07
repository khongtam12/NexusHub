package iuh.fit.contactservice.service;

import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.ContactSearchCriteria;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.repository.ChannelRepository;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.ContactNoteRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.StringWriter;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ContactServiceSearchTest {

    private static final String TENANT_ID = "tenant-1";
    private static final Pageable PAGE = Pageable.ofSize(20);

    @Mock
    private ContactRepository contactRepository;
    @Mock
    private ContactMapper contactMapper;
    @Mock
    private ChannelRepository channelRepository;
    @Mock
    private ContactNoteRepository contactNoteRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private TaxonomyServiceClient taxonomyServiceClient;
    @Mock
    private CompanyRepository companyRepository;
    @Mock
    private AttributeValueService attributeValueService;
    @Mock
    private SegmentService segmentService;
    @Mock
    private TransactionTemplate transactionTemplate;

    private ContactService service;

    @BeforeEach
    void setUp() {
        service = new ContactService(contactRepository, contactMapper, channelRepository, contactNoteRepository,
                eventPublisher, taxonomyServiceClient, companyRepository, attributeValueService, segmentService,
                transactionTemplate);
        when(taxonomyServiceClient.getTagsForEntities(any())).thenReturn(Map.of());
        when(contactMapper.toContactResponse(any())).thenAnswer(invocation -> ContactResponse.builder()
                .id(invocation.<Contact>getArgument(0).getId()).build());
    }

    private static ContactSearchCriteria withTag(String... tagIds) {
        return new ContactSearchCriteria(null, null, null, List.of(tagIds), null, null);
    }

    @SuppressWarnings("unchecked")
    private void repositoryReturns(Contact... contacts) {
        when(contactRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(contacts)));
    }

    @Test
    void searchWithoutTagNeverAsksTaxonomyForTaggedIds() {
        repositoryReturns(Contact.builder().id("c1").tenantId(TENANT_ID).build());

        Page<ContactResponse> page = service.searchContacts(TENANT_ID, ContactSearchCriteria.empty(), PAGE);

        assertThat(page.getContent()).extracting(ContactResponse::getId).containsExactly("c1");
        verify(taxonomyServiceClient, never()).listEntityIdsForTag(anyString(), anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void tagWithoutContactsReturnsEmptyPageWithoutQuerying() {
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", TENANT_ID, "CONTACT")).thenReturn(List.of());

        Page<ContactResponse> page = service.searchContacts(TENANT_ID, withTag("tag-1"), PAGE);

        assertThat(page.getTotalElements()).isZero();
        verify(contactRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void taggedContactsAreQueriedOnce() {
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", TENANT_ID, "CONTACT")).thenReturn(List.of("c1"));
        repositoryReturns(Contact.builder().id("c1").tenantId(TENANT_ID).build());

        Page<ContactResponse> page = service.searchContacts(TENANT_ID, withTag("tag-1"), PAGE);

        assertThat(page.getContent()).extracting(ContactResponse::getId).containsExactly("c1");
        verify(contactRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void severalTagsMatchContactsCarryingAnyOfThem() {
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", TENANT_ID, "CONTACT")).thenReturn(List.of("c1", "c2"));
        when(taxonomyServiceClient.listEntityIdsForTag("tag-2", TENANT_ID, "CONTACT")).thenReturn(List.of("c2", "c3"));
        repositoryReturns(Contact.builder().id("c1").tenantId(TENANT_ID).build());

        service.searchContacts(TENANT_ID, withTag("tag-1", "tag-2"), PAGE);

        verify(taxonomyServiceClient).listEntityIdsForTag("tag-1", TENANT_ID, "CONTACT");
        verify(taxonomyServiceClient).listEntityIdsForTag("tag-2", TENANT_ID, "CONTACT");
        verify(contactRepository).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportOfTagWithoutContactsWritesHeaderOnly() throws Exception {
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", TENANT_ID, "CONTACT")).thenReturn(List.of());
        StringWriter out = new StringWriter();

        service.exportContacts(TENANT_ID, withTag("tag-1"), null, out);

        assertThat(out.toString().strip().lines()).containsExactly(
                "id,name,email,phone,companyName,status,type,createdAt");
        verify(contactRepository, never()).findAll(any(Specification.class), any(Sort.class));
    }

    @Test
    void blankTextFiltersAreTreatedAsAbsent() {
        ContactSearchCriteria criteria = new ContactSearchCriteria(null, null, "  ", List.of(" ", "t1", " t1 "), null, null);

        assertThat(criteria.q()).isNull();
        assertThat(criteria.tagIds()).containsExactly("t1");
        assertThat(new ContactSearchCriteria(null, null, null, null, null, null).hasTagFilter()).isFalse();
    }
}
