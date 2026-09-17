package iuh.fit.contactservice.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContactChannelTest {

    @Test
    void tenantLuonLayTheoContact() {
        Contact contact = Contact.builder().tenantId("tenant-1").build();
        ContactChannel channel = ContactChannel.builder()
                .contact(contact)
                .channelType(ChannelType.TELEGRAM)
                .externalUserId("555")
                .tenantId("gia-tri-sai")
                .build();

        channel.syncTenantFromContact();

        assertThat(channel.getTenantId()).isEqualTo("tenant-1");
    }

    @Test
    void doiContact_thiTenantDoiTheo() {
        ContactChannel channel = ContactChannel.builder()
                .contact(Contact.builder().tenantId("tenant-1").build())
                .build();
        channel.syncTenantFromContact();

        channel.setContact(Contact.builder().tenantId("tenant-1b").build());
        channel.syncTenantFromContact();

        assertThat(channel.getTenantId()).isEqualTo("tenant-1b");
    }
}
