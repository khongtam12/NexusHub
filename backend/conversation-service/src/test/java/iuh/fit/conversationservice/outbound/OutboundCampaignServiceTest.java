package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import iuh.fit.conversationservice.outbound.dto.CampaignRequest;
import iuh.fit.conversationservice.outbound.dto.CampaignResponse;
import iuh.fit.conversationservice.outbound.dto.ScheduleCampaignRequest;
import iuh.fit.conversationservice.outbound.dto.TestSendRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.service.CampaignAudienceResolver;
import iuh.fit.conversationservice.outbound.service.CampaignContentRenderer;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import iuh.fit.conversationservice.outbound.service.EmailCampaignDispatcher;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignService;
import iuh.fit.conversationservice.repository.TeamInboxChannelMappingRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import iuh.fit.conversationservice.service.EmailTemplateRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OutboundCampaignServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final OutboundCampaignRepository campaignRepository = mock(OutboundCampaignRepository.class);
    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final TeamInboxRepository teamInboxRepository = mock(TeamInboxRepository.class);
    private final TeamInboxChannelMappingRepository mappingRepository = mock(TeamInboxChannelMappingRepository.class);
    private final CampaignSenderValidator senderValidator = mock(CampaignSenderValidator.class);
    private final CampaignAudienceResolver audienceResolver = mock(CampaignAudienceResolver.class);
    private final EmailCampaignDispatcher emailDispatcher = mock(EmailCampaignDispatcher.class);
    private final OutboundCampaignService service = new OutboundCampaignService(campaignRepository, recipientRepository,
            teamInboxRepository, mappingRepository, senderValidator, audienceResolver,
            new CampaignContentRenderer(new EmailTemplateRenderer(), "https://app.test"), emailDispatcher,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private TeamInbox support;

    @BeforeEach
    void setUp() {
        support = new TeamInbox("inbox-support");
        support.setTenantId("t1");
        support.setName("Support");
        when(campaignRepository.save(any(OutboundCampaign.class))).thenAnswer(inv -> {
            OutboundCampaign saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId("camp-1");
            }
            return saved;
        });
    }

    private static CampaignRequest emailRequest() {
        return CampaignRequest.builder().name("  Black Friday ").channel(CampaignChannel.EMAIL).channelId("ch-1")
                .segmentId("s-1").subject("Ưu đãi").body("<p>Hi {{contact.name}}</p>").build();
    }

    private OutboundCampaign stored(CampaignStatus status, CampaignChannel channel) {
        OutboundCampaign campaign = OutboundCampaign.builder().id("camp-1").tenantId("t1").name("BF")
                .channel(channel).channelId("ch-1").segmentId("s-1").subject("Ưu đãi").body("Hi")
                .status(status).createdAt(NOW).updatedAt(NOW).build();
        when(campaignRepository.findByIdAndTenantId("camp-1", "t1")).thenReturn(Optional.of(campaign));
        return campaign;
    }

    @Test
    void createsDraftWithTrimmedNameAndChannelInboxAsDefaultReplyInbox() {
        when(mappingRepository.findByChannelId("ch-1"))
                .thenReturn(Optional.of(TeamInboxChannelMapping.builder().inbox(support).channelId("ch-1").build()));

        CampaignResponse response = service.create("t1", "agent-1", emailRequest());

        assertThat(response.getName()).isEqualTo("Black Friday");
        assertThat(response.getStatus()).isEqualTo(CampaignStatus.DRAFT);
        assertThat(response.getReplyInboxId()).isEqualTo("inbox-support");
        assertThat(response.getCreatedBy()).isEqualTo("agent-1");
        verify(senderValidator).requireChannel("t1", "ch-1", CampaignChannel.EMAIL);
        verify(audienceResolver).requireContactSegment("t1", "s-1");
    }

    @Test
    void rejectsDuplicateNameAndEmailWithoutSubject() {
        when(campaignRepository.existsByTenantIdAndNameIgnoreCase("t1", "Black Friday")).thenReturn(true);
        assertThatThrownBy(() -> service.create("t1", "agent-1", emailRequest()))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NAME_DUPLICATED);

        CampaignRequest noSubject = emailRequest();
        noSubject.setName("Other");
        noSubject.setSubject(" ");
        assertThatThrownBy(() -> service.create("t1", "agent-1", noSubject))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_CONTENT_REQUIRED);
    }

    @Test
    void rejectsReplyInboxOfAnotherTenant() {
        TeamInbox foreign = new TeamInbox("inbox-x");
        foreign.setTenantId("t2");
        when(teamInboxRepository.findById("inbox-x")).thenReturn(Optional.of(foreign));
        CampaignRequest request = emailRequest();
        request.setReplyInboxId("inbox-x");

        assertThatThrownBy(() -> service.create("t1", "agent-1", request))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_INBOX);
    }

    @Test
    void onlyDraftsCanBeEditedOrDeleted() {
        stored(CampaignStatus.SCHEDULED, CampaignChannel.EMAIL);

        assertThatThrownBy(() -> service.update("t1", "camp-1", emailRequest()))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_EDITABLE);
        assertThatThrownBy(() -> service.delete("t1", "camp-1"))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_EDITABLE);
    }

    @Test
    void scheduleChecksSenderAndRejectsPastTime() {
        OutboundCampaign campaign = stored(CampaignStatus.DRAFT, CampaignChannel.EMAIL);

        assertThatThrownBy(() -> service.schedule("t1", "camp-1",
                ScheduleCampaignRequest.builder().scheduledAt(NOW.minusSeconds(3600)).build()))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_INVALID_SCHEDULE);

        CampaignResponse response = service.schedule("t1", "camp-1", null);

        assertThat(response.getStatus()).isEqualTo(CampaignStatus.SCHEDULED);
        assertThat(campaign.getScheduledAt()).isEqualTo(NOW);
        verify(senderValidator).requireSendable("t1", "ch-1", CampaignChannel.EMAIL);
    }

    @Test
    void cancelOnlyScheduledOrSending() {
        stored(CampaignStatus.SENT, CampaignChannel.EMAIL);
        assertThatThrownBy(() -> service.cancel("t1", "camp-1"))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_CANCELLABLE);

        OutboundCampaign sending = stored(CampaignStatus.SENDING, CampaignChannel.EMAIL);
        service.cancel("t1", "camp-1");
        assertThat(sending.getStatus()).isEqualTo(CampaignStatus.CANCELLED);
    }

    @Test
    void testSendOnlyForEmailWithValidAddress() {
        stored(CampaignStatus.DRAFT, CampaignChannel.TELEGRAM);
        assertThatThrownBy(() -> service.sendTest("t1", "camp-1", TestSendRequest.builder().email("a@b.test").build()))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_TEST_NOT_SUPPORTED);

        stored(CampaignStatus.DRAFT, CampaignChannel.EMAIL);
        assertThatThrownBy(() -> service.sendTest("t1", "camp-1", TestSendRequest.builder().email("bad").build()))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_TEST_NOT_SUPPORTED);
        verifyNoInteractions(emailDispatcher);
    }

    @Test
    void testEmailCarriesThePreviewUnsubscribeFooter() {
        stored(CampaignStatus.DRAFT, CampaignChannel.EMAIL);
        MailboxResponse mailbox = MailboxResponse.builder().id("mb-1").mailboxEmail("support@shop.test").build();
        when(senderValidator.requireSendable("t1", "ch-1", CampaignChannel.EMAIL))
                .thenReturn(new CampaignSenderValidator.Sender(null, mailbox));

        service.sendTest("t1", "camp-1", TestSendRequest.builder().email("me@shop.test").build());

        ArgumentCaptor<CampaignContentRenderer.EmailContent> content =
                ArgumentCaptor.forClass(CampaignContentRenderer.EmailContent.class);
        verify(emailDispatcher).sendTest(eq("t1"), eq("system:campaign:camp-1"), eq(mailbox), eq("me@shop.test"),
                content.capture());
        assertThat(content.getValue().html()).contains("https://app.test/unsubscribe/preview");
        assertThat(content.getValue().subject()).isEqualTo("[Test] Ưu đãi");
    }

    @Test
    void campaignOfAnotherTenantIsNotFound() {
        when(campaignRepository.findByIdAndTenantId("camp-1", "t2")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get("t2", "camp-1"))
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND);
    }

    @Test
    void recipientExportIsScopedToTenant() {
        OutboundCampaign campaign = stored(CampaignStatus.SENT, CampaignChannel.EMAIL);
        when(recipientRepository.findByCampaign_IdOrderByContactNameAscIdAsc("camp-1")).thenReturn(List.of(
                OutboundCampaignRecipient.builder().campaign(campaign).contactId("c-1").contactName("An")
                        .address("an@mail.test").status(RecipientStatus.SENT).build()));

        String csv = new String(service.exportRecipientsCsv("t1", "camp-1", ZoneId.of("UTC")),
                StandardCharsets.UTF_8);
        assertThat(csv).contains("c-1,An,an@mail.test,SENT");

        assertThatThrownBy(() -> service.exportRecipientsCsv("t2", "camp-1", ZoneId.of("UTC")))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND));
        verify(recipientRepository, times(1)).findByCampaign_IdOrderByContactNameAscIdAsc("camp-1");
    }

    @Test
    void scheduledCampaignGoesBackToDraftWithoutSchedule() {
        OutboundCampaign campaign = stored(CampaignStatus.SCHEDULED, CampaignChannel.TELEGRAM);
        campaign.setScheduledAt(NOW.plusSeconds(3600));

        CampaignResponse response = service.unschedule("t1", "camp-1");

        assertThat(response.getStatus()).isEqualTo(CampaignStatus.DRAFT);
        assertThat(response.getScheduledAt()).isNull();
        assertThat(campaign.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void onlyScheduledCampaignCanGoBackToDraft() {
        for (CampaignStatus status : List.of(CampaignStatus.DRAFT, CampaignStatus.SENDING, CampaignStatus.SENT,
                CampaignStatus.CANCELLED, CampaignStatus.FAILED)) {
            stored(status, CampaignChannel.TELEGRAM);

            assertThatThrownBy(() -> service.unschedule("t1", "camp-1"))
                    .extracting(e -> ((AppException) e).getErrorCode())
                    .isEqualTo(ErrorCode.CAMPAIGN_NOT_UNSCHEDULABLE);
        }
        verify(campaignRepository, never()).save(any());
    }

    @Test
    void duplicateCopiesContentIntoNewDraftOwnedByCaller() {
        OutboundCampaign source = stored(CampaignStatus.SENT, CampaignChannel.EMAIL);
        source.setReplyInbox(support);
        source.setScheduledAt(NOW.minusSeconds(60));
        source.setStartedAt(NOW.minusSeconds(60));
        source.setFinishedAt(NOW);
        source.setFailureReason("boom");
        source.setCreatedBy("agent-1");

        service.duplicate("t1", "agent-2", "camp-1");

        ArgumentCaptor<OutboundCampaign> saved = ArgumentCaptor.forClass(OutboundCampaign.class);
        verify(campaignRepository).save(saved.capture());
        OutboundCampaign copy = saved.getValue();
        assertThat(copy).isNotSameAs(source);
        assertThat(copy.getId()).isEqualTo("camp-1");
        assertThat(copy.getName()).isEqualTo("BF (bản sao)");
        assertThat(copy.getTenantId()).isEqualTo("t1");
        assertThat(copy.getChannel()).isEqualTo(CampaignChannel.EMAIL);
        assertThat(copy.getChannelId()).isEqualTo("ch-1");
        assertThat(copy.getSegmentId()).isEqualTo("s-1");
        assertThat(copy.getReplyInbox()).isSameAs(support);
        assertThat(copy.getSubject()).isEqualTo("Ưu đãi");
        assertThat(copy.getBody()).isEqualTo("Hi");
        assertThat(copy.getStatus()).isEqualTo(CampaignStatus.DRAFT);
        assertThat(copy.getCreatedBy()).isEqualTo("agent-2");
        assertThat(copy.getCreatedAt()).isEqualTo(NOW);
        assertThat(copy.getScheduledAt()).isNull();
        assertThat(copy.getStartedAt()).isNull();
        assertThat(copy.getFinishedAt()).isNull();
        assertThat(copy.getFailureReason()).isNull();
        verifyNoInteractions(senderValidator, audienceResolver);
    }

    @Test
    void duplicateNameSkipsTakenCopiesAndStaysWithinLimit() {
        OutboundCampaign source = stored(CampaignStatus.CANCELLED, CampaignChannel.TELEGRAM);
        when(campaignRepository.existsByTenantIdAndNameIgnoreCase("t1", "BF (bản sao)")).thenReturn(true);
        when(campaignRepository.existsByTenantIdAndNameIgnoreCase("t1", "BF (bản sao 2)")).thenReturn(true);

        assertThat(service.duplicate("t1", "agent-1", "camp-1").getName()).isEqualTo("BF (bản sao 3)");

        source.setName("x".repeat(150));
        String longCopy = service.duplicate("t1", "agent-1", "camp-1").getName();
        assertThat(longCopy).hasSize(150).endsWith(" (bản sao)");
    }

    @Test
    void duplicateDropsArchivedReplyInbox() {
        OutboundCampaign source = stored(CampaignStatus.FAILED, CampaignChannel.TELEGRAM);
        support.setArchived(true);
        source.setReplyInbox(support);

        CampaignResponse response = service.duplicate("t1", "agent-1", "camp-1");

        assertThat(response.getReplyInboxId()).isNull();
    }
}
