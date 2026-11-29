package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.service.CampaignAudienceResolver;
import iuh.fit.conversationservice.outbound.service.CampaignChannelDispatcher;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import iuh.fit.conversationservice.outbound.service.DeliveryOutcome;
import iuh.fit.conversationservice.outbound.service.EmptyCampaignContentException;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignRunner;
import iuh.fit.conversationservice.outbound.service.PreparedDelivery;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class OutboundCampaignRunnerTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final OutboundCampaignRepository campaignRepository = mock(OutboundCampaignRepository.class);
    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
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
        runner = new OutboundCampaignRunner(campaignRepository, recipientRepository, conversationRepository,
                audienceResolver, senderValidator, List.of(dispatcher), transactionManager,
                Clock.fixed(NOW, ZoneOffset.UTC), 10, 20, 15);
        campaign = OutboundCampaign.builder().id("camp-1").tenantId("t1").channel(CampaignChannel.EMAIL)
                .channelId("ch-1").segmentId("s-1").status(CampaignStatus.SENDING).startedAt(NOW).build();
        when(campaignRepository.findById("camp-1")).thenReturn(Optional.of(campaign));
    }

    private OutboundCampaignRecipient pending(String id) {
        OutboundCampaignRecipient recipient = OutboundCampaignRecipient.builder().id(id)
                .status(RecipientStatus.PENDING).build();
        when(recipientRepository.findById(id)).thenReturn(Optional.of(recipient));
        return recipient;
    }

    private void readyToSend(String... recipientIds) {
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(true);
        when(senderValidator.requireSendable(any(), any(), any())).thenReturn(new CampaignSenderValidator.Sender(null, null));
        when(recipientRepository.findPendingIds(eq("camp-1"), any())).thenReturn(List.of(recipientIds));
        when(recipientRepository.claimPending(any(), eq(NOW))).thenReturn(1);
    }

    @SuppressWarnings("unchecked")
    private Supplier<DeliveryOutcome> prepares(OutboundCampaignRecipient recipient, String conversationId,
            boolean created, DeliveryOutcome outcome) {
        Supplier<DeliveryOutcome> send = mock(Supplier.class);
        when(send.get()).thenReturn(outcome);
        when(dispatcher.prepare(eq(campaign), eq(recipient), any()))
                .thenReturn(new PreparedDelivery(conversationId, created, send));
        return send;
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
        verify(dispatcher, never()).prepare(any(), any(), any());
    }

    @Test
    void deliversOnlyAfterThePreparedConversationIsCommitted() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        Supplier<DeliveryOutcome> send = prepares(first, "conv-1", true, DeliveryOutcome.SENT);

        runner.processTick("camp-1");

        InOrder order = inOrder(dispatcher, recipientRepository, transactionManager, send);
        order.verify(dispatcher).prepare(eq(campaign), eq(first), any());
        order.verify(recipientRepository).save(first);
        order.verify(transactionManager).commit(any());
        order.verify(send).get();
        order.verify(recipientRepository).markSentIfDispatched("r-1", NOW);
    }

    @Test
    void unconfirmedDeliveryLeavesRecipientDispatched() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        prepares(first, "conv-1", true, DeliveryOutcome.DISPATCHED);

        runner.processTick("camp-1");

        verify(recipientRepository, never()).markSentIfDispatched(anyString(), any());
        verify(recipientRepository, never()).markFailedIfDispatched(anyString(), anyString(), any());
        verify(conversationRepository, never()).delete(any(Conversation.class));
    }

    @Test
    void deliveryThatThrowsIsTreatedAsUnconfirmed() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        Supplier<DeliveryOutcome> send = prepares(first, "conv-1", true, DeliveryOutcome.SENT);
        when(send.get()).thenThrow(new IllegalStateException("socket closed"));

        runner.processTick("camp-1");

        verify(recipientRepository, never()).markSentIfDispatched(anyString(), any());
        verify(recipientRepository, never()).markFailedIfDispatched(anyString(), anyString(), any());
        assertThat(first.getStatus()).isEqualTo(RecipientStatus.PENDING);
    }

    @Test
    void rejectedDeliveryFailsRecipientAndDiscardsTheConversationItCreated() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        prepares(first, "conv-1", true, DeliveryOutcome.REJECTED);
        when(recipientRepository.markFailedIfDispatched("r-1", "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).thenReturn(1);
        Conversation created = Conversation.builder().id("conv-1").status(ConversationStatus.RESOLVED)
                .outboundCampaignId("camp-1").build();
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(created));

        runner.processTick("camp-1");

        verify(conversationRepository).delete(created);
        verify(recipientRepository).detachConversation("r-1");
    }

    @Test
    void rejectedDeliveryKeepsAReusedConversation() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        prepares(first, "conv-open", false, DeliveryOutcome.REJECTED);
        when(recipientRepository.markFailedIfDispatched("r-1", "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).thenReturn(1);

        runner.processTick("camp-1");

        verify(conversationRepository, never()).delete(any(Conversation.class));
        verify(recipientRepository, never()).detachConversation(anyString());
    }

    @Test
    void rejectedDeliveryKeepsAConversationTheCustomerAlreadyReopened() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        prepares(first, "conv-1", true, DeliveryOutcome.REJECTED);
        when(recipientRepository.markFailedIfDispatched("r-1", "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).thenReturn(1);
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.of(Conversation.builder().id("conv-1")
                .status(ConversationStatus.PENDING_AGENT).outboundCampaignId("camp-1").build()));

        runner.processTick("camp-1");

        verify(conversationRepository, never()).delete(any(Conversation.class));
    }

    @Test
    void prepareFailureMarksRecipientFailedWithoutStoppingTheBatch() {
        readyToSend("r-1", "r-2");
        OutboundCampaignRecipient first = pending("r-1");
        OutboundCampaignRecipient second = pending("r-2");
        when(dispatcher.prepare(eq(campaign), eq(first), any())).thenThrow(new IllegalStateException("empty body"));
        Supplier<DeliveryOutcome> secondSend = prepares(second, "conv-2", true, DeliveryOutcome.DISPATCHED);

        runner.processTick("camp-1");

        verify(secondSend).get();
        assertThat(first.getStatus()).isEqualTo(RecipientStatus.FAILED);
        assertThat(first.getError()).isEqualTo("DELIVERY_FAILED");
        assertThat(first.getFailureReason()).isEqualTo(RecipientFailureReason.DELIVERY_FAILED);
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.SENDING);
    }

    @Test
    void emptyContentIsReportedWithItsOwnReason() {
        readyToSend("r-1");
        OutboundCampaignRecipient first = pending("r-1");
        when(dispatcher.prepare(eq(campaign), eq(first), any()))
                .thenThrow(new EmptyCampaignContentException("empty body"));

        runner.processTick("camp-1");

        assertThat(first.getStatus()).isEqualTo(RecipientStatus.FAILED);
        assertThat(first.getFailureReason()).isEqualTo(RecipientFailureReason.EMPTY_CONTENT);
    }

    @Test
    void skipsCancelledCampaign() {
        campaign.setStatus(CampaignStatus.CANCELLED);

        runner.processTick("camp-1");

        verifyNoInteractions(audienceResolver, senderValidator);
        verify(dispatcher, never()).prepare(any(), any(), any());
        verify(recipientRepository, never()).saveAll(anyIterable());
    }

    @Test
    void stopsTheBatchWhenCampaignIsCancelledMidway() {
        readyToSend("r-1");
        pending("r-1");
        when(campaignRepository.findById("camp-1")).thenReturn(Optional.of(campaign), Optional.of(
                OutboundCampaign.builder().id("camp-1").status(CampaignStatus.CANCELLED).build()));

        runner.processTick("camp-1");

        verify(recipientRepository, never()).claimPending(any(), any());
        verify(dispatcher, never()).prepare(any(), any(), any());
    }

    @Test
    void keepsSendingWhileAudienceIsTemporarilyUnavailable() {
        campaign.setStartedAt(NOW.minus(Duration.ofMinutes(5)));
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(false);
        when(audienceResolver.resolve(any(), any(), any(), any())).thenThrow(new IllegalStateException("503"));

        runner.processTick("camp-1");

        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.SENDING);
        verifyNoInteractions(senderValidator);
    }

    @Test
    void failsCampaignWhenAudienceStaysUnavailablePastTheTimeout() {
        campaign.setStartedAt(NOW.minus(Duration.ofMinutes(15)));
        when(recipientRepository.existsByCampaign_Id("camp-1")).thenReturn(false);
        when(audienceResolver.resolve(any(), any(), any(), any())).thenThrow(new IllegalStateException("503"));

        runner.processTick("camp-1");

        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.FAILED);
        assertThat(campaign.getFailureReason()).isEqualTo(ErrorCode.CAMPAIGN_AUDIENCE_UNAVAILABLE.getMessage());
    }
}
