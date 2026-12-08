package iuh.fit.contactservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.ContactSearchCriteria;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ContactServiceTaxonomyOutageTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CONTACT_ID = "contact-1";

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

        Contact contact = Contact.builder().id(CONTACT_ID).tenantId(TENANT_ID).build();
        when(contactRepository.findByIdIn(List.of(CONTACT_ID))).thenReturn(List.of(contact));
        when(contactRepository.findByTenantIdAndId(TENANT_ID, CONTACT_ID)).thenReturn(contact);
        when(contactMapper.toContactResponse(contact)).thenAnswer(invocation -> ContactResponse.builder()
                .id(CONTACT_ID)
                .name("Nguyen Van A")
                .companyName("Acme")
                .build());
    }

    private FeignException taxonomyUnavailable() {
        Request request = Request.create(Request.HttpMethod.POST, "http://taxonomy/api/v1/tags/assignments/batch",
                Map.of(), new byte[0], StandardCharsets.UTF_8, null);
        return new FeignException.ServiceUnavailable("taxonomy down", request, null, null);
    }

    @Test
    void batchStillReturnsContactsWhenTaxonomyIsDown() {
        when(taxonomyServiceClient.getTagsForEntities(any())).thenThrow(taxonomyUnavailable());

        List<ContactResponse> contacts = service.getContactsByIds(List.of(CONTACT_ID));

        assertThat(contacts).singleElement().satisfies(contact -> {
            assertThat(contact.getName()).isEqualTo("Nguyen Van A");
            assertThat(contact.getCompanyName()).isEqualTo("Acme");
            assertThat(contact.getTags()).isEmpty();
        });
    }

    @Test
    void contactDetailStillLoadsWhenTaxonomyIsDown() {
        when(taxonomyServiceClient.getTagsForEntities(any())).thenThrow(taxonomyUnavailable());

        ContactResponse contact = service.getContactById(CONTACT_ID, TENANT_ID);

        assertThat(contact.getName()).isEqualTo("Nguyen Van A");
        assertThat(contact.getTags()).isEmpty();
    }

    @Test
    void tagsAreStillAttachedWhenTaxonomyIsUp() {
        TagResponse tag = new TagResponse();
        when(taxonomyServiceClient.getTagsForEntities(any())).thenReturn(Map.of(CONTACT_ID, List.of(tag)));

        List<ContactResponse> contacts = service.getContactsByIds(List.of(CONTACT_ID));

        assertThat(contacts).singleElement().satisfies(contact ->
                assertThat(contact.getTags()).containsExactly(tag));
    }

    @Test
    void tagFilterFailsLoudlyWhenTaxonomyIsDown() {
        // Dropping the tag filter would list contacts the user did not ask for.
        when(taxonomyServiceClient.listEntityIdsForTag(anyString(), anyString(), anyString()))
                .thenThrow(taxonomyUnavailable());
        ContactSearchCriteria criteria = new ContactSearchCriteria(null, null, null, List.of("tag-1"), null, null);

        assertThatThrownBy(() -> service.searchContacts(TENANT_ID, criteria, Pageable.ofSize(20)))
                .isInstanceOfSatisfying(ResponseStatusException.class, e ->
                        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
