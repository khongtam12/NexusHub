package iuh.fit.conversationservice.repository;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.dto.projection.AgentWorkloadProjection;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.InboxChannelView;
import iuh.fit.conversationservice.model.TeamInbox;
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
import static org.assertj.core.api.Assertions.tuple;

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

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void viewerScopeAppliesBeforePagingAndNeverWidensOnUnknownScope() {
        var own = save("t1", "WEB_WIDGET", ConversationStatus.AGENT_HANDLED, "member", 2);
        var other = save("t1", "WEB_WIDGET", ConversationStatus.AGENT_HANDLED, "other", 1);
        var unassigned = save("t1", "WEB_WIDGET", ConversationStatus.PENDING_AGENT, null, 3);
        var team = iuh.fit.conversationservice.model.TeamInbox.builder().tenantId("t1").name("Support").build();
        entityManager.persist(team);
        entityManager.persist(iuh.fit.conversationservice.model.TeamInboxMember.builder()
                .tenantId("t1").inbox(team).memberId("member").build());
        unassigned.setInbox(team);
        entityManager.persist(iuh.fit.conversationservice.model.ConversationMention.builder()
                .tenantId("t1").conversation(other).messageId("message").mentionedAgentId("user").build());
        save("t2", "WEB_WIDGET", ConversationStatus.AGENT_HANDLED, "member", 1);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
        var config = json.putObject("conversation_access");
        var viewer = new iuh.fit.conversationservice.service.access.ConversationVisibility.Viewer(
                "t1", "user", new iuh.fit.conversationservice.service.access.MemberPermissions("member", "AGENT", json));
        config.put("access", "ALL_CONVERSATIONS");
        assertThat(conversationRepository.findAll(viewer.visible())).extracting(Conversation::getId)
                .containsExactlyInAnyOrder(own.getId(), other.getId(), unassigned.getId());
        config.put("access", "ASSIGNED_TO_THEIR_TEAMS_ONLY");
        assertThat(conversationRepository.findAll(viewer.visible(), PageRequest.of(0, 1)).getContent())
                .extracting(Conversation::getId).hasSize(1)
                .allMatch(id -> id.equals(own.getId()) || id.equals(unassigned.getId()));
        assertThat(conversationRepository.count(viewer.visible())).isEqualTo(2);
        config.put("access", "ASSIGNED_TO_THEM_ONLY");
        assertThat(conversationRepository.findAll(viewer.visible())).extracting(Conversation::getId)
                .containsExactly(own.getId());
        config.put("access", "MENTIONS_OR_URL_ONLY");
        assertThat(conversationRepository.findAll(viewer.visible())).extracting(Conversation::getId)
                .containsExactly(other.getId());
        config.put("access", "ALL_EXCEPT_ASSIGNED_TO");
        assertThat(conversationRepository.count(viewer.visible())).isZero();
    }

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
    void balancedWorkloadReturnsActiveCountForEachAgentInTheGivenInbox() {
        var support = TeamInbox.builder().tenantId("t1").name("Support").build();
        var anotherInbox = TeamInbox.builder().tenantId("t1").name("Another inbox").build();
        entityManager.persist(support);
        entityManager.persist(anotherInbox);

        save("t1", "WEB_WIDGET", ConversationStatus.AGENT_HANDLED, "busy-agent", 1).setInbox(support);
        save("t1", "EMAIL", ConversationStatus.AGENT_HANDLED, "busy-agent", 2).setInbox(support);
        save("t1", "EMAIL", ConversationStatus.RESOLVED, "busy-agent", 3).setInbox(support);
        save("t1", "EMAIL", ConversationStatus.AGENT_HANDLED, "busy-agent", 4).setInbox(anotherInbox);
        save("t1", "WEB_WIDGET", ConversationStatus.AGENT_HANDLED, "available-agent", 5).setInbox(support);
        entityManager.flush();

        assertThat(conversationRepository.countActiveConversationsByAgentIdsAndInbox(
                List.of("busy-agent", "available-agent", "idle-agent"), support.getId()))
                .extracting(AgentWorkloadProjection::getAgentId, AgentWorkloadProjection::getActiveCount)
                .containsExactlyInAnyOrder(tuple("busy-agent", 2L), tuple("available-agent", 1L));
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
