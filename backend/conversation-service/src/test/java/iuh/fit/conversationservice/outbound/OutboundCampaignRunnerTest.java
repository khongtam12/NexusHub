package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.service.CampaignAudienceResolver;
import iuh.fit.conversationservice.outbound.service.CampaignChannelDispatcher;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OutboundCampaignRunnerTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final OutboundCampaignRepository campaignRepository = mock(OutboundCampaignRepository.class);
    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final CampaignAudienceResolver audienceResolver = mock(CampaignAudienceResolver.class);
    private final CampaignSenderValidator senderValidator = mock(CampaignSenderValidator.class);
    private final CampaignChannelDispatcher dispatcher = mock(CampaignChannelDispatcher.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private OutboundCampaignRunner runner;
    private OutboundCampaign campaign;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(dispatcher.channel()).thenReturn(CampaignChannel.EMAIL);
        runner = new OutboundCampaignRunner(campaignRepository, recipientRepository, audienceResolver, senderValidator,
                List.of(dispatcher), transactionManager, Clock.fixed(NOW, ZoneOffset.UTC), 10, 20);
        campaign = OutboundCampaign.builder().id("camp-1").tenantId("t1").channel(CampaignChannel.EMAIL)
                .channelId("ch-1").segmentId("s-1").status(CampaignStatus.SENDING).build();
        when(campaignRepository.findById("camp-1")).thenReturn(Optional.of(campaign));
    }

    @Test
    @SuppressWarnings("unchecked")
    void firstTickSnapshotsRecipientsWithTokensOnlyForEligibleEmail() {
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(false);
        when(audienceResolver.resolve("t1", CampaignChannel.EMAIL, "ch-1", "s-1")).thenReturn(
                new CampaignAudienceResolver.Audience(List.of(
                        new CampaignAudienceResolver.Candidate("a", "A", null, "a@mail.test", null),
                        new CampaignAudienceResolver.Candidate("b", "B", null, null, RecipientSkipReason.NO_EMAIL))));
        when(senderValidator.requireSendable(any(), any(), any())).thenReturn(new CampaignSenderValidator.Sender(null, null));
        when(recipientRepository.findPendingIds(eq("camp-1"), any())).thenReturn(List.of());

        runner.processTick("camp-1");

        ArgumentCaptor<List<OutboundCampaignRecipient>> saved = ArgumentCaptor.forClass(List.class);
        verify(recipientRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(OutboundCampaignRecipient::getStatus)
                .containsExactly(RecipientStatus.PENDING, RecipientStatus.SKIPPED);
        assertThat(saved.getValue().get(0).getUnsubscribeToken()).isNotBlank();
        assertThat(saved.getValue().get(1).getUnsubscribeToken()).isNull();
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.SENT);
    }

    @Test
    void failsCampaignWhenSenderIsNoLongerSendable() {
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(true);
        when(senderValidator.requireSendable(any(), any(), any()))
                .thenThrow(new AppException(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE));

        runner.processTick("camp-1");

        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.FAILED);
        assertThat(campaign.getFailureReason()).isEqualTo(ErrorCode.CAMPAIGN_SENDER_NOT_SENDABLE.getMessage());
        verify(dispatcher, never()).dispatch(any(), any(), any());
    }

    @Test
    void dispatchesClaimedRecipientsAndMarksFailuresWithoutStoppingTheBatch() {
        OutboundCampaignRecipient first = OutboundCampaignRecipient.builder().id("r-1").status(RecipientStatus.PENDING).build();
        OutboundCampaignRecipient second = OutboundCampaignRecipient.builder().id("r-2").status(RecipientStatus.PENDING).build();
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(true);
        when(senderValidator.requireSendable(any(), any(), any())).thenReturn(new CampaignSenderValidator.Sender(null, null));
        when(recipientRepository.findPendingIds(eq("camp-1"), any())).thenReturn(List.of("r-1", "r-2"));
        when(recipientRepository.claimPending(any(), eq(NOW))).thenReturn(1);
        when(recipientRepository.findById("r-1")).thenReturn(Optional.of(first));
        when(recipientRepository.findById("r-2")).thenReturn(Optional.of(second));
        doThrow(new IllegalStateException("smtp down")).when(dispatcher).dispatch(eq(campaign), eq(first), any());

        runner.processTick("camp-1");

        verify(dispatcher).dispatch(eq(campaign), eq(second), any());
        assertThat(first.getStatus()).isEqualTo(RecipientStatus.FAILED);
        assertThat(first.getError()).isEqualTo("DELIVERY_FAILED");
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.SENDING);
    }

    @Test
    void skipsCancelledCampaign() {
        campaign.setStatus(CampaignStatus.CANCELLED);

        runner.processTick("camp-1");

        verifyNoInteractions(audienceResolver, senderValidator);
        verify(dispatcher, never()).dispatch(any(), any(), any());
        verify(recipientRepository, never()).saveAll(anyIterable());
    }
}
