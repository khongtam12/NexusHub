package iuh.fit.conversationservice.outbound;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class OutboundRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");
    private static EmbeddedPostgres postgres;

    @TestConfiguration
    static class EmbeddedPostgresConfig {
        @Bean
        DataSource dataSource() throws IOException {
            if (postgres == null) {
                postgres = EmbeddedPostgres.start();
            }
            return postgres.getPostgresDatabase();
        }
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        if (postgres != null) {
            postgres.close();
            postgres = null;
        }
    }

    @Autowired
    private OutboundCampaignRepository campaignRepository;
    @Autowired
    private OutboundCampaignRecipientRepository recipientRepository;
    @Autowired
    private ConversationRepository conversationRepository;

    private OutboundCampaign campaign(String tenant, String name, CampaignStatus status, Instant scheduledAt) {
        return campaignRepository.save(OutboundCampaign.builder()
                .tenantId(tenant).name(name).channel(CampaignChannel.EMAIL).channelId("ch-1").segmentId("s-1")
                .subject("Hi").body("<p>Hi</p>").status(status).scheduledAt(scheduledAt)
                .createdAt(NOW).updatedAt(NOW).build());
    }

    private OutboundCampaignRecipient recipient(OutboundCampaign campaign, String contactId, RecipientStatus status,
            String conversationId) {
        return recipientRepository.save(OutboundCampaignRecipient.builder()
                .campaign(campaign).tenantId(campaign.getTenantId()).contactId(contactId)
                .address(contactId + "@mail.test").status(status).conversationId(conversationId).build());
    }

    @Test
    void searchFiltersByStatusAndChannelWithinTenant() {
        OutboundCampaign emailDraft = campaign("t1", "Email draft", CampaignStatus.DRAFT, null);
        OutboundCampaign emailSent = campaign("t1", "Email sent", CampaignStatus.SENT, null);
        OutboundCampaign telegramDraft = campaign("t1", "Telegram draft", CampaignStatus.DRAFT, null);
        telegramDraft.setChannel(CampaignChannel.TELEGRAM);
        campaignRepository.save(telegramDraft);
        campaign("t2", "Other tenant", CampaignStatus.DRAFT, null);
        PageRequest page = PageRequest.of(0, 10);

        assertThat(campaignRepository.search("t1", null, null, page).getContent())
                .extracting(OutboundCampaign::getId)
                .containsExactlyInAnyOrder(emailDraft.getId(), emailSent.getId(), telegramDraft.getId());
        assertThat(campaignRepository.search("t1", null, CampaignChannel.TELEGRAM, page).getContent())
                .extracting(OutboundCampaign::getId)
                .containsExactly(telegramDraft.getId());
        assertThat(campaignRepository.search("t1", CampaignStatus.DRAFT, CampaignChannel.EMAIL, page).getContent())
                .extracting(OutboundCampaign::getId)
                .containsExactly(emailDraft.getId());
        assertThat(campaignRepository.search("t1", CampaignStatus.SENT, null, page).getContent())
                .extracting(OutboundCampaign::getId)
                .containsExactly(emailSent.getId());
    }

    @Test
    void dueCampaignIsClaimedOnlyOnce() {
        OutboundCampaign due = campaign("t1", "Due", CampaignStatus.SCHEDULED, NOW.minusSeconds(60));
        campaign("t1", "Later", CampaignStatus.SCHEDULED, NOW.plusSeconds(3600));
        campaign("t1", "Draft", CampaignStatus.DRAFT, null);

        assertThat(campaignRepository.findDueIds(NOW, PageRequest.of(0, 10))).containsExactly(due.getId());
        assertThat(campaignRepository.claimDue(due.getId(), NOW)).isEqualTo(1);
        assertThat(campaignRepository.claimDue(due.getId(), NOW)).isZero();
        assertThat(campaignRepository.findById(due.getId()).orElseThrow().getStatus()).isEqualTo(CampaignStatus.SENDING);
        assertThat(campaignRepository.findSendingIds()).containsExactly(due.getId());
    }

    @Test
    void pendingRecipientIsClaimedOnceAndCountsGroupByStatus() {
        OutboundCampaign c = campaign("t1", "Counts", CampaignStatus.SENDING, NOW);
        OutboundCampaignRecipient pending = recipient(c, "a", RecipientStatus.PENDING, null);
        recipient(c, "b", RecipientStatus.PENDING, null);
        recipient(c, "c", RecipientStatus.SKIPPED, null);

        assertThat(recipientRepository.findPendingIds(c.getId(), PageRequest.of(0, 1))).hasSize(1);
        assertThat(recipientRepository.claimPending(pending.getId(), NOW)).isEqualTo(1);
        assertThat(recipientRepository.claimPending(pending.getId(), NOW)).isZero();

        Map<RecipientStatus, Long> counts = recipientRepository.countByStatus(List.of(c.getId())).stream()
                .collect(Collectors.toMap(OutboundCampaignRecipientRepository.StatusCount::getStatus,
                        OutboundCampaignRecipientRepository.StatusCount::getTotal));
        assertThat(counts).containsEntry(RecipientStatus.PENDING, 1L)
                .containsEntry(RecipientStatus.DISPATCHED, 1L)
                .containsEntry(RecipientStatus.SKIPPED, 1L);
    }

    @Test
    void sentAndRepliedMarksApplyOnceAndOnlyAfterDispatch() {
        OutboundCampaign c = campaign("t1", "Replies", CampaignStatus.SENDING, NOW);
        recipient(c, "a", RecipientStatus.DISPATCHED, "conv-a");
        recipient(c, "b", RecipientStatus.PENDING, "conv-b");

        assertThat(recipientRepository.markSentByConversation("conv-a", NOW)).isEqualTo(1);
        assertThat(recipientRepository.markSentByConversation("conv-a", NOW)).isZero();
        assertThat(recipientRepository.markReplied("conv-a", NOW)).isEqualTo(1);
        assertThat(recipientRepository.markReplied("conv-a", NOW.plusSeconds(5))).isZero();
        assertThat(recipientRepository.markReplied("conv-b", NOW)).isZero();
        assertThat(recipientRepository.countReplied(List.of(c.getId())))
                .extracting(OutboundCampaignRecipientRepository.ReplyCount::getTotal).containsExactly(1L);
    }

    @Test
    void failedMarkOnlyHitsDispatchedRecipientOfSameCampaign() {
        OutboundCampaign c = campaign("t1", "Failures", CampaignStatus.SENDING, NOW);
        OutboundCampaign other = campaign("t1", "Other", CampaignStatus.SENDING, NOW);
        OutboundCampaignRecipient dispatched = recipient(c, "a", RecipientStatus.DISPATCHED, "conv-f");
        recipient(c, "b", RecipientStatus.SENT, "conv-s");

        assertThat(recipientRepository.markFailedByConversation("conv-f", other.getId(), "boom", RecipientFailureReason.DELIVERY_FAILED)).isZero();
        assertThat(recipientRepository.markFailedByConversation("conv-s", c.getId(), "boom", RecipientFailureReason.DELIVERY_FAILED)).isZero();
        assertThat(recipientRepository.markFailedByConversation("conv-f", c.getId(), "SMTP 550", RecipientFailureReason.DELIVERY_FAILED)).isEqualTo(1);

        OutboundCampaignRecipient failed = recipientRepository.findById(dispatched.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(RecipientStatus.FAILED);
        assertThat(failed.getError()).isEqualTo("SMTP 550");
        assertThat(failed.getFailureReason()).isEqualTo(RecipientFailureReason.DELIVERY_FAILED);
    }

    @Test
    void deliveryOutcomeMarksOnlyApplyToDispatchedRecipients() {
        OutboundCampaign c = campaign("t1", "Outcomes", CampaignStatus.SENDING, NOW);
        OutboundCampaignRecipient dispatched = recipient(c, "a", RecipientStatus.DISPATCHED, "conv-a");
        OutboundCampaignRecipient alreadySent = recipient(c, "b", RecipientStatus.SENT, "conv-b");
        OutboundCampaignRecipient rejected = recipient(c, "c", RecipientStatus.DISPATCHED, "conv-c");

        assertThat(recipientRepository.markSentIfDispatched(dispatched.getId(), NOW)).isEqualTo(1);
        assertThat(recipientRepository.markFailedIfDispatched(dispatched.getId(), "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).isZero();
        assertThat(recipientRepository.markFailedIfDispatched(alreadySent.getId(), "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).isZero();
        assertThat(recipientRepository.markFailedIfDispatched(rejected.getId(), "DELIVERY_FAILED", RecipientFailureReason.DELIVERY_FAILED)).isEqualTo(1);
        assertThat(recipientRepository.detachConversation(rejected.getId())).isEqualTo(1);

        assertThat(recipientRepository.findById(dispatched.getId()).orElseThrow())
                .extracting(OutboundCampaignRecipient::getStatus, OutboundCampaignRecipient::getSentAt)
                .containsExactly(RecipientStatus.SENT, NOW);
        assertThat(recipientRepository.findById(alreadySent.getId()).orElseThrow().getStatus())
                .isEqualTo(RecipientStatus.SENT);
        OutboundCampaignRecipient failed = recipientRepository.findById(rejected.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(RecipientStatus.FAILED);
        assertThat(failed.getError()).isEqualTo("DELIVERY_FAILED");
        assertThat(failed.getConversationId()).isNull();
    }

    @Test
    void channelDeliveryFailureOnlyHitsUnrepliedSentRecipientOfSameCampaign() {
        OutboundCampaign c = campaign("t1", "Telegram", CampaignStatus.SENDING, NOW);
        OutboundCampaign other = campaign("t1", "Telegram other", CampaignStatus.SENDING, NOW);
        OutboundCampaignRecipient sent = recipient(c, "a", RecipientStatus.SENT, "conv-tg");
        OutboundCampaignRecipient otherSent = recipient(other, "a", RecipientStatus.SENT, "conv-tg");
        OutboundCampaignRecipient dispatched = recipient(c, "b", RecipientStatus.DISPATCHED, "conv-d");
        OutboundCampaignRecipient replied = recipient(c, "r", RecipientStatus.SENT, "conv-r");
        replied.setRepliedAt(NOW);
        recipientRepository.save(replied);
        recipient(c, "s", RecipientStatus.SKIPPED, "conv-s");

        assertThat(recipientRepository.markDeliveryFailed("conv-tg", c.getId(), "blocked", RecipientFailureReason.BOT_BLOCKED)).isEqualTo(1);
        assertThat(recipientRepository.markDeliveryFailed("conv-d", c.getId(), "blocked", RecipientFailureReason.BOT_BLOCKED)).isEqualTo(1);
        assertThat(recipientRepository.markDeliveryFailed("conv-r", c.getId(), "blocked", RecipientFailureReason.BOT_BLOCKED)).isZero();
        assertThat(recipientRepository.markDeliveryFailed("conv-s", c.getId(), "blocked", RecipientFailureReason.BOT_BLOCKED)).isZero();

        assertThat(recipientRepository.findById(sent.getId()).orElseThrow())
                .extracting(OutboundCampaignRecipient::getStatus, OutboundCampaignRecipient::getError,
                        OutboundCampaignRecipient::getFailureReason)
                .containsExactly(RecipientStatus.FAILED, "blocked", RecipientFailureReason.BOT_BLOCKED);
        assertThat(recipientRepository.findById(otherSent.getId()).orElseThrow().getStatus())
                .isEqualTo(RecipientStatus.SENT);
        assertThat(recipientRepository.findById(dispatched.getId()).orElseThrow().getStatus())
                .isEqualTo(RecipientStatus.FAILED);
        assertThat(recipientRepository.findById(replied.getId()).orElseThrow().getStatus())
                .isEqualTo(RecipientStatus.SENT);
    }

    @Test
    void contactsWithConversationOnChannelAreScopedByTenantAndChannel() {
        LocalDateTime at = LocalDateTime.of(2026, 11, 7, 9, 0);
        conversationRepository.save(Conversation.builder().tenantId("t1").contactId("a").channelId("bot-1")
                .channelType("TELEGRAM").status(ConversationStatus.RESOLVED).createdAt(at).build());
        conversationRepository.save(Conversation.builder().tenantId("t1").contactId("b").channelId("bot-2")
                .channelType("TELEGRAM").status(ConversationStatus.RESOLVED).createdAt(at).build());
        conversationRepository.save(Conversation.builder().tenantId("t2").contactId("c").channelId("bot-1")
                .channelType("TELEGRAM").status(ConversationStatus.RESOLVED).createdAt(at).build());

        assertThat(conversationRepository.findContactIdsWithConversationOnChannel("t1", "bot-1", List.of("a", "b", "c")))
                .containsExactly("a");
    }
}
