package iuh.fit.contactservice.service;

import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.CreateGuestContactRequest;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.ChannelType;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactChannel;
import iuh.fit.contactservice.repository.ChannelRepository;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.ContactNoteRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContactServiceGuestContactTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String GUEST_ID = "555";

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
        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation ->
                ((TransactionCallback<?>) invocation.getArgument(0)).doInTransaction(null));
        service = new ContactService(contactRepository, contactMapper, channelRepository, contactNoteRepository,
                eventPublisher, taxonomyServiceClient, companyRepository, attributeValueService, segmentService,
                transactionTemplate);
    }

    private CreateGuestContactRequest request() {
        return CreateGuestContactRequest.builder()
                .tenantId(TENANT_ID)
                .guestId(GUEST_ID)
                .name("Lan")
                .channelType("TELEGRAM")
                .build();
    }

    @Test
    void khachDaCo_thiTraLaiContactCu() {
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.of(Contact.builder().id("contact-cu").tenantId(TENANT_ID).name("Lan").build()));

        assertThat(service.getOrCreateGuestContact(request())).isEqualTo("contact-cu");
        verify(contactRepository, never()).saveAndFlush(any());
    }

    @Test
    void khachMoi_thiTaoContactKemDinhDanhKenh() {
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.empty());
        when(contactRepository.saveAndFlush(any(Contact.class))).thenAnswer(invocation -> {
            Contact contact = invocation.getArgument(0);
            contact.setId("contact-moi");
            return contact;
        });

        assertThat(service.getOrCreateGuestContact(request())).isEqualTo("contact-moi");

        ArgumentCaptor<Contact> captor = ArgumentCaptor.forClass(Contact.class);
        verify(contactRepository).saveAndFlush(captor.capture());
        ContactChannel channel = captor.getValue().getChannels().get(0);
        assertThat(channel.getChannelType()).isEqualTo(ChannelType.TELEGRAM);
        assertThat(channel.getExternalUserId()).isEqualTo(GUEST_ID);
    }

    @Test
    void haiRequestCungTaoContact_benThuaDocLaiContactBenThang() {
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(Contact.builder().id("contact-ben-thang").tenantId(TENANT_ID).build()));
        when(contactRepository.saveAndFlush(any(Contact.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key ux_contact_channels_tenant_channel_user"));

        assertThat(service.getOrCreateGuestContact(request())).isEqualTo("contact-ben-thang");
    }

    @Test
    void viPhamRangBuocMaDocLaiKhongThay_thiNemLoiGoc() {
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.empty());
        when(contactRepository.saveAndFlush(any(Contact.class)))
                .thenThrow(new DataIntegrityViolationException("loi rang buoc khac"));

        assertThatThrownBy(() -> service.getOrCreateGuestContact(request()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("loi rang buoc khac");
    }

    @Test
    void khachMoi_luuEmailVaPhoneDaChuanHoa() {
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.empty());
        when(contactRepository.saveAndFlush(any(Contact.class))).thenAnswer(inv -> inv.getArgument(0));
        CreateGuestContactRequest request = request();
        request.setEmail(" Lan@Example.com ");
        request.setPhone(" 0901234567 ");

        service.getOrCreateGuestContact(request);

        ArgumentCaptor<Contact> saved = ArgumentCaptor.forClass(Contact.class);
        verify(contactRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("lan@example.com");
        assertThat(saved.getValue().getPhone()).isEqualTo("0901234567");
    }

    @Test
    void khachDaCoEmail_khongBiGhiDe() {
        Contact existing = Contact.builder().id("contact-cu").tenantId(TENANT_ID).name("Lan")
                .email("cu@example.com").build();
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.of(existing));
        CreateGuestContactRequest request = request();
        request.setEmail("moi@example.com");

        service.getOrCreateGuestContact(request);

        assertThat(existing.getEmail()).isEqualTo("cu@example.com");
    }

    @Test
    void khachChuaCoEmail_thiDuocDien() {
        Contact existing = Contact.builder().id("contact-cu").tenantId(TENANT_ID).name("Lan").build();
        when(contactRepository.findByTenantAndChannelUser(TENANT_ID, ChannelType.TELEGRAM, GUEST_ID))
                .thenReturn(Optional.of(existing));
        CreateGuestContactRequest request = request();
        request.setEmail("moi@example.com");

        service.getOrCreateGuestContact(request);

        assertThat(existing.getEmail()).isEqualTo("moi@example.com");
        verify(contactRepository).save(existing);
    }
}
