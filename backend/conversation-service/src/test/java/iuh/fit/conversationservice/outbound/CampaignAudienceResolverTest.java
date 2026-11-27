package iuh.fit.conversationservice.outbound;

import feign.FeignException;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.SegmentContact;
import iuh.fit.conversationservice.outbound.dto.SegmentContactPage;
import iuh.fit.conversationservice.outbound.dto.SegmentSummary;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.service.CampaignAudienceResolver;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CampaignAudienceResolverTest {

    private final ContactServiceClient contactClient = mock(ContactServiceClient.class);
    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final CampaignAudienceResolver resolver = new CampaignAudienceResolver(contactClient, conversationRepository, 3);

    @BeforeEach
    void setUp() {
        when(contactClient.getSegment("t1", "s1"))
                .thenReturn(SegmentSummary.builder().id("s1").tenantId("t1").entityType("CONTACT").build());
    }

    private static SegmentContact contact(String id, String email, Boolean subscribed, String... telegramIds) {
        List<SegmentContact.Channel> channels = Arrays.stream(telegramIds)
                .map(tg -> SegmentContact.Channel.builder().channelType("TELEGRAM").externalUserId(tg).build())
                .toList();
        return SegmentContact.builder().id(id).name("Name " + id).email(email).emailSubscribed(subscribed)
                .channels(channels).build();
    }

    private void segment(SegmentContact... contacts) {
        when(contactClient.getSegmentContacts(eq("t1"), eq("s1"), eq(0), anyInt()))
                .thenReturn(SegmentContactPage.builder().content(List.of(contacts)).last(true)
                        .totalElements(contacts.length).build());
    }

    @Test
    void emailSkipsMissingUnsubscribedAndDuplicateAddresses() {
        segment(contact("a", "A@mail.test", true), contact("b", null, true),
                contact("c", "c@mail.test", false));
        CampaignAudienceResolver.Audience audience = resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s1");

        assertThat(audience.eligibleCount()).isEqualTo(1);
        assertThat(audience.skippedByReason())
                .containsEntry(RecipientSkipReason.NO_EMAIL, 1L)
                .containsEntry(RecipientSkipReason.UNSUBSCRIBED, 1L);
    }

    @Test
    void emailTreatsSameAddressCaseInsensitivelyAsDuplicate() {
        segment(contact("a", "a@mail.test", true), contact("b", "A@MAIL.test", true));
        CampaignAudienceResolver.Audience audience = resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s1");

        assertThat(audience.candidates()).extracting(CampaignAudienceResolver.Candidate::skipReason)
                .containsExactly(null, RecipientSkipReason.DUPLICATE_ADDRESS);
    }

    @Test
    void telegramRequiresChatWithThatBotAndSingleIdentity() {
        segment(contact("a", null, true, "111"), contact("b", null, true, "222"),
                contact("c", null, true, "333", "444"));
        when(conversationRepository.findContactIdsWithConversationOnChannel(eq("t1"), eq("bot"), any()))
                .thenReturn(List.of("a", "c"));

        CampaignAudienceResolver.Audience audience = resolver.resolve("t1", CampaignChannel.TELEGRAM, "bot", "s1");

        assertThat(audience.candidates()).extracting(CampaignAudienceResolver.Candidate::address)
                .containsExactly("111", "222", null);
        assertThat(audience.candidates()).extracting(CampaignAudienceResolver.Candidate::skipReason)
                .containsExactly(null, RecipientSkipReason.NO_TELEGRAM_CHAT,
                        RecipientSkipReason.MULTIPLE_TELEGRAM_IDENTITIES);
    }

    @Test
    void rejectsSegmentAboveRecipientLimit() {
        when(contactClient.getSegmentContacts(eq("t1"), eq("s1"), eq(0), anyInt()))
                .thenReturn(SegmentContactPage.builder().content(List.of()).last(false).totalElements(4).build());

        assertThatThrownBy(() -> resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_TOO_MANY_RECIPIENTS);
    }

    @Test
    void rejectsCompanySegment() {
        when(contactClient.getSegment("t1", "s2"))
                .thenReturn(SegmentSummary.builder().id("s2").tenantId("t1").entityType("COMPANY").build());

        assertThatThrownBy(() -> resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s2"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
    }

    @Test
    void segmentRemovedWhileLoadingIsReportedAsInvalidSegment() {
        FeignException notFound = mock(FeignException.class);
        when(notFound.status()).thenReturn(404);
        when(contactClient.getSegmentContacts(eq("t1"), eq("s1"), eq(0), anyInt())).thenThrow(notFound);

        assertThatThrownBy(() -> resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s1"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_SEGMENT);
    }

    @Test
    void contactServiceOutageIsRethrownAsTemporaryFailure() {
        FeignException unavailable = mock(FeignException.class);
        when(unavailable.status()).thenReturn(503);
        when(contactClient.getSegmentContacts(eq("t1"), eq("s1"), eq(0), anyInt())).thenThrow(unavailable);

        assertThatThrownBy(() -> resolver.resolve("t1", CampaignChannel.EMAIL, "ch", "s1")).isSameAs(unavailable);
    }
}
