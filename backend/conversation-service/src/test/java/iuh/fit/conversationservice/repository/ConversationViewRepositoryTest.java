package iuh.fit.conversationservice.repository;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.InboxChannelView;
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
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class ConversationViewRepositoryTest {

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
    private ConversationRepository conversationRepository;

    private Conversation save(String tenant, String channelType, ConversationStatus status, String agentId, int minutesAgo) {
        LocalDateTime at = LocalDateTime.of(2026, 11, 7, 10, 0).minusMinutes(minutesAgo);
        return conversationRepository.save(Conversation.builder()
                .tenantId(tenant)
                .channelType(channelType)
                .status(status)
                .assignedAgentId(agentId)
                .createdAt(at)
                .lastMessageSentAt(at)
                .build());
    }

    @Test
    void needsTeammateInputCountsOnlyTheGivenTenant() {
        save("t1", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 1);
        save("t1", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 2);
        save("t2", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 3);
        save("t1", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 4);

        assertThat(conversationRepository.countNeedsTeammateInput("t1")).isEqualTo(2);
        assertThat(conversationRepository.countNeedsTeammateInput("t2")).isEqualTo(1);
    }

    @Test
    void needsTeammateInputListsBotHandledOfTenantWithoutSpamNewestFirst() {
        Conversation newer = save("t1", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 1);
        Conversation older = save("t1", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 5);
        Conversation spam = save("t1", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 2);
        spam.setIsSpam(true);
        conversationRepository.save(spam);
        save("t2", "WEB_WIDGET", ConversationStatus.BOT_HANDLED, null, 3);
        save("t1", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 4);

        List<Conversation> page = conversationRepository.findNeedsTeammateInput("t1", PageRequest.of(0, 10)).getContent();

        assertThat(page).extracting(Conversation::getId).containsExactly(newer.getId(), older.getId());
        assertThat(conversationRepository.countNeedsTeammateInput("t1")).isEqualTo(2);
    }

    @Test
    void escalatedListsHandedOffUnresolvedConversationsByLatestHandoff() {
        LocalDateTime base = LocalDateTime.of(2026, 11, 7, 9, 0);
        Conversation pending = save("t1", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 1);
        pending.setLastHandoffAt(base.plusMinutes(10));
        Conversation claimed = save("t1", "TELEGRAM", ConversationStatus.AGENT_HANDLED, "a1", 2);
        claimed.setLastHandoffAt(base.plusMinutes(30));
        Conversation resolved = save("t1", "WEB_WIDGET", ConversationStatus.RESOLVED, "a1", 3);
        resolved.setLastHandoffAt(base.plusMinutes(40));
        Conversation spam = save("t1", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 4);
        spam.setLastHandoffAt(base.plusMinutes(50));
        spam.setIsSpam(true);
        Conversation otherTenant = save("t2", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 5);
        otherTenant.setLastHandoffAt(base.plusMinutes(60));
        conversationRepository.saveAll(List.of(pending, claimed, resolved, spam, otherTenant));
        save("t1", "EMAIL", ConversationStatus.PENDING_AGENT, null, 6);

        List<Conversation> page = conversationRepository.findEscalated("t1", PageRequest.of(0, 10)).getContent();

        assertThat(page).extracting(Conversation::getId).containsExactly(claimed.getId(), pending.getId());
        assertThat(conversationRepository.countEscalated("t1")).isEqualTo(2);
    }

    @Test
    void channelViewListsOnlyOwnHandledConversationsOfThatChannelGroup() {
        Conversation newer = save("t1", "TELEGRAM", ConversationStatus.AGENT_HANDLED, "a1", 1);
        Conversation older = save("t1", "FB_MESSENGER", ConversationStatus.AGENT_HANDLED, "a1", 5);
        save("t1", "EMAIL", ConversationStatus.AGENT_HANDLED, "a1", 2);
        save("t1", "TELEGRAM", ConversationStatus.AGENT_HANDLED, "a2", 3);
        save("t1", "TELEGRAM", ConversationStatus.RESOLVED, "a1", 4);
        save("t2", "TELEGRAM", ConversationStatus.AGENT_HANDLED, "a1", 6);

        List<String> social = InboxChannelView.SOCIAL.getChannelTypes();
        List<Conversation> page = conversationRepository
                .findAssignedByChannelTypes("t1", "a1", social, PageRequest.of(0, 10)).getContent();

        assertThat(page).extracting(Conversation::getId).containsExactly(newer.getId(), older.getId());
        assertThat(conversationRepository.countAssignedByChannelTypes("t1", "a1", social)).isEqualTo(2);
        assertThat(conversationRepository.countAssignedByChannelTypes("t1", "a1",
                InboxChannelView.EMAIL.getChannelTypes())).isEqualTo(1);
        assertThat(conversationRepository.countAssignedByChannelTypes("t1", "a1",
                InboxChannelView.MESSENGER.getChannelTypes())).isZero();
    }
}
