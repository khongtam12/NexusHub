package iuh.fit.conversationservice.repository;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.model.*;
import jakarta.persistence.EntityManager;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Chạy trên Postgres thật (embedded): kiểm tra các câu JPQL tự viết và cột Instant của SLA. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class SlaRepositoryTest {

    private static final String TENANT = "tenant-1";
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
    private SlaPolicyRepository policyRepository;
    @Autowired
    private ConversationSlaRepository slaRepository;
    @Autowired
    private ConversationSlaTargetRepository targetRepository;
    @Autowired
    private EntityManager entityManager;

    private final java.util.Map<String,String> inboxByName = new java.util.HashMap<>();

    private SlaPolicy policy(String name, boolean isDefault, boolean active, String tenant, String... inboxIds) {
        var inboxes = new LinkedHashSet<TeamInbox>();
        for (String id : inboxIds) {
            var inbox = TeamInbox.builder().tenantId(tenant).name(id).build();
            entityManager.persist(inbox);
            inboxes.add(inbox);
            inboxByName.put(tenant + id, inbox.getId());
        }
        return policyRepository.save(SlaPolicy.builder().tenantId(tenant).name(name).defaultPolicy(isDefault)
                .active(active).firstResponseMinutes(60).inboxes(inboxes).build());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void findsActivePolicyForInboxAndDefault() {
        policy("VIP", false, true, TENANT, "inbox-a", "inbox-b");
        policy("Tắt", false, false, TENANT, "inbox-c");
        policy("Mặc định", true, true, TENANT);
        policy("Tenant khác", false, true, "tenant-2", "inbox-a");
        flushAndClear();

        assertThat(policyRepository.findActiveForInbox(TENANT, inboxByName.get(TENANT + "inbox-b"))).extracting(SlaPolicy::getName).containsExactly("VIP");
        assertThat(policyRepository.findActiveForInbox(TENANT, inboxByName.get(TENANT + "inbox-c"))).isEmpty();
        assertThat(policyRepository.findFirstByTenantIdAndDefaultPolicyTrueAndActiveTrue(TENANT))
                .get().extracting(SlaPolicy::getName).isEqualTo("Mặc định");
        assertThat(policyRepository.findAllForTenant(TENANT)).extracting(SlaPolicy::getName)
                .containsExactly("Mặc định", "Tắt", "VIP");
    }

    @Test
    void detectsTakenInboxesAndDuplicateNames() {
        SlaPolicy vip = policy("VIP", false, true, TENANT, "inbox-a");
        policy("Khác", false, true, "tenant-2", "inbox-b");
        flushAndClear();

        assertThat(policyRepository.findInboxesTakenByOtherPolicies(TENANT, Set.of(inboxByName.get(TENANT + "inbox-a"), inboxByName.get("tenant-2inbox-b")), null))
                .containsExactly(inboxByName.get(TENANT + "inbox-a"));
        assertThat(policyRepository.findInboxesTakenByOtherPolicies(TENANT, Set.of(inboxByName.get(TENANT + "inbox-a")), vip.getId())).isEmpty();
        assertThat(policyRepository.existsDuplicateName(TENANT, "vip", null)).isTrue();
        assertThat(policyRepository.existsDuplicateName(TENANT, "VIP", vip.getId())).isFalse();
        assertThat(policyRepository.existsDuplicateName("tenant-2", "vip", null)).isFalse();
    }

    @Test
    void persistsConversationSlaAndFindsOverdueTargetsInOrder() {
        Instant now = Instant.parse("2026-11-02T03:00:00Z");
        String first = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        String second = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        String third = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        targetRepository.save(target(first, now.minusSeconds(60), SlaTargetStatus.ACTIVE));
        targetRepository.save(target(first, now.minusSeconds(600), SlaTargetStatus.ACTIVE));
        targetRepository.save(target(second, now.plusSeconds(60), SlaTargetStatus.ACTIVE));
        targetRepository.save(target(third, now.minusSeconds(60), SlaTargetStatus.MET));
        flushAndClear();

        List<ConversationSlaTarget> overdue =
                targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus.ACTIVE, now);
        assertThat(overdue).extracting(ConversationSlaTarget::getDueAt)
                .containsExactly(now.minusSeconds(600), now.minusSeconds(60));
        assertThat(slaRepository.findById(first)).get().extracting(ConversationSla::getAttachedAt).isEqualTo(now);
        assertThat(targetRepository.findByConversationIdOrderByStartedAtAsc(first)).hasSize(2);
    }

    @Autowired
    private ConversationRepository conversationRepository;

    private String conversation(String tenant, ConversationStatus status) {
        var conversation = conversationRepository.save(Conversation.builder().tenantId(tenant).status(status).build());
        slaRepository.save(ConversationSla.builder().conversation(conversation).tenantId(tenant)
                .attachedAt(Instant.parse("2026-11-02T03:00:00Z")).build());
        return conversation.getId();
    }

    private void target(String conversationId, String tenant, SlaTargetStatus status, Instant warnAt, Instant dueAt, Instant completedAt) {
        targetRepository.save(ConversationSlaTarget.builder().tenantId(tenant).sla(entityManager.getReference(ConversationSla.class, conversationId))
                .metric(SlaMetric.FIRST_RESPONSE).targetMinutes(60).startedAt(dueAt.minusSeconds(3600))
                .warnAt(warnAt).dueAt(dueAt).completedAt(completedAt).status(status).build());
    }

    @Test
    void warningViewListsOpenConversationsWithWarnedOrBreachedTargetsOrderedByDueDate() {
        Instant now = Instant.parse("2026-11-02T03:00:00Z");
        String breached = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        target(breached, TENANT, SlaTargetStatus.BREACHED, now.minusSeconds(1200), now.minusSeconds(600), null);
        String warned = conversation(TENANT, ConversationStatus.PENDING_AGENT);
        target(warned, TENANT, SlaTargetStatus.ACTIVE, now.minusSeconds(60), now.plusSeconds(1800), null);
        String notYet = conversation(TENANT, ConversationStatus.PENDING_AGENT);
        target(notYet, TENANT, SlaTargetStatus.ACTIVE, now.plusSeconds(60), now.plusSeconds(900), null);
        String resolved = conversation(TENANT, ConversationStatus.RESOLVED);
        target(resolved, TENANT, SlaTargetStatus.BREACHED, now.minusSeconds(1200), now.minusSeconds(600), null);
        String completed = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        target(completed, TENANT, SlaTargetStatus.BREACHED, now.minusSeconds(1200), now.minusSeconds(600), now.minusSeconds(60));
        String otherTenant = conversation("tenant-2", ConversationStatus.AGENT_HANDLED);
        target(otherTenant, "tenant-2", SlaTargetStatus.BREACHED, now.minusSeconds(1200), now.minusSeconds(600), null);
        String twoTargets = conversation(TENANT, ConversationStatus.AGENT_HANDLED);
        target(twoTargets, TENANT, SlaTargetStatus.ACTIVE, now.minusSeconds(30), now.plusSeconds(300), null);
        target(twoTargets, TENANT, SlaTargetStatus.BREACHED, now.minusSeconds(4000), now.minusSeconds(3600), null);
        flushAndClear();

        var firstPage = targetRepository.findWarningConversationIds(TENANT, now, PageRequest.of(0, 2));
        assertThat(firstPage.getContent()).containsExactly(twoTargets, breached);
        assertThat(firstPage.getTotalElements()).isEqualTo(3);
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(targetRepository.findWarningConversationIds(TENANT, now, PageRequest.of(1, 2)).getContent())
                .containsExactly(warned);

        assertThat(targetRepository.findOpenByConversationIds(List.of(twoTargets, completed, notYet)))
                .extracting(ConversationSlaTarget::getConversationId)
                .containsExactlyInAnyOrder(twoTargets, twoTargets, notYet);
    }

    private ConversationSlaTarget target(String conversationId, Instant dueAt, SlaTargetStatus status) {
        return ConversationSlaTarget.builder().tenantId(TENANT).sla(entityManager.getReference(ConversationSla.class, conversationId))
                .metric(SlaMetric.FIRST_RESPONSE).targetMinutes(60).startedAt(dueAt.minusSeconds(3600))
                .warnAt(dueAt.minusSeconds(720)).dueAt(dueAt).status(status).build();
    }
}
