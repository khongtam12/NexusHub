package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.UnsubscribeInfoResponse;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.service.CampaignUnsubscribeService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class CampaignUnsubscribeServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final ContactServiceClient contactServiceClient = mock(ContactServiceClient.class);
    private final CampaignUnsubscribeService service =
            new CampaignUnsubscribeService(recipientRepository, contactServiceClient, Clock.fixed(NOW, ZoneOffset.UTC));

    private OutboundCampaignRecipient recipient() {
        OutboundCampaignRecipient recipient = OutboundCampaignRecipient.builder().id("r-1").tenantId("t1")
                .contactId("contact-1").address("an.nguyen@mail.test").unsubscribeToken("tok").build();
        when(recipientRepository.findByUnsubscribeToken("tok")).thenReturn(Optional.of(recipient));
        return recipient;
    }

    @Test
    void infoMasksEmailAndDoesNotChangeAnything() {
        recipient();

        UnsubscribeInfoResponse info = service.info("tok");

        assertThat(info.getMaskedEmail()).isEqualTo("an***@mail.test");
        assertThat(info.isUnsubscribed()).isFalse();
        verifyNoInteractions(contactServiceClient);
    }

    @Test
    void unsubscribeUpdatesContactOnlyOnce() {
        OutboundCampaignRecipient recipient = recipient();

        service.unsubscribe("tok");
        UnsubscribeInfoResponse second = service.unsubscribe("tok");

        verify(contactServiceClient, times(1)).unsubscribeContacts("t1", Map.of("contactIds", List.of("contact-1")));
        assertThat(recipient.getUnsubscribedAt()).isEqualTo(NOW);
        assertThat(second.isUnsubscribed()).isTrue();
    }

    @Test
    void unknownTokenIsNotFound() {
        when(recipientRepository.findByUnsubscribeToken(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.unsubscribe("nope"))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_UNSUBSCRIBE_NOT_FOUND);
        verify(contactServiceClient, never()).unsubscribeContacts(any(), any());
    }
}
