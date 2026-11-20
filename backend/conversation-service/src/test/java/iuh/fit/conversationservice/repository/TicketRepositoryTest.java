package iuh.fit.conversationservice.repository;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class TicketRepositoryTest {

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
    private TicketCounterRepository counterRepository;
    @Autowired
    private TicketRepository ticketRepository;
    @Autowired
    private TicketTypeRepository typeRepository;
    @Autowired
    private EntityManager entityManager;

    private TicketType type(String tenant, String name) {
        return typeRepository.save(TicketType.builder().tenantId(tenant).name(name)
                .fields(List.of(TicketFieldDefinition.builder().key("f_1").label("Mã đơn")
                        .type(TicketFieldType.SELECT).required(true).options(List.of("A", "B")).build()))
                .build());
    }

    private Ticket ticket(String tenant, String conversationId, long number, String typeId) {
        entityManager.createNativeQuery("insert into conversations(id,tenant_id,unread_count,version) values (:id,:tenant,0,0) on conflict (id) do nothing")
                .setParameter("id", conversationId).setParameter("tenant", tenant).executeUpdate();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("f_1", "A");
        values.put("f_2", 12.5);
        values.put("f_3", true);
        Instant now = Instant.parse("2026-11-02T03:00:00Z");
        return Ticket.builder().tenantId(tenant).conversation(entityManager.getReference(Conversation.class, conversationId)).number(number).type(entityManager.getReference(TicketType.class, typeId))
                .title("Hoàn tiền").status(TicketStatus.SUBMITTED).fieldValues(values)
                .source(TicketSource.AGENT).createdAt(now).updatedAt(now).build();
    }

    @Test
    void counterIsSequentialPerTenant() {
        assertThat(counterRepository.nextNumber("t-1")).isEqualTo(1);
        assertThat(counterRepository.nextNumber("t-1")).isEqualTo(2);
        assertThat(counterRepository.nextNumber("t-2")).isEqualTo(1);
        assertThat(counterRepository.nextNumber("t-1")).isEqualTo(3);
    }

    @Test
    void jsonbColumnsRoundTrip() {
        TicketType type = type("t-1", "Hoàn tiền");
        Ticket saved = ticketRepository.save(ticket("t-1", "c-1", 1, type.getId()));
        entityManager.flush();
        entityManager.clear();

        Ticket loaded = ticketRepository.findByConversationId("c-1").orElseThrow();
        assertThat(loaded.getId()).isEqualTo(saved.getId());
        assertThat(loaded.getFieldValues()).containsEntry("f_1", "A").containsEntry("f_2", 12.5).containsEntry("f_3", true);
        assertThat(loaded.getPriority()).isEqualTo(TicketPriority.NORMAL);

        TicketType loadedType = typeRepository.findByIdAndTenantId(type.getId(), "t-1").orElseThrow();
        assertThat(loadedType.getFields()).singleElement()
                .satisfies(f -> {
                    assertThat(f.getType()).isEqualTo(TicketFieldType.SELECT);
                    assertThat(f.getOptions()).containsExactly("A", "B");
                    assertThat(f.isRequired()).isTrue();
                });
        assertThat(typeRepository.findByIdAndTenantId(type.getId(), "t-2")).isEmpty();
        assertThat(ticketRepository.findByIdAndTenantId(saved.getId(), "t-2")).isEmpty();
        assertThat(ticketRepository.existsByTypeId(type.getId())).isTrue();
    }

    @Test
    void oneTicketPerConversation() {
        TicketType type = type("t-1", "Hoàn tiền");
        ticketRepository.saveAndFlush(ticket("t-1", "c-1", 1, type.getId()));

        assertThatThrownBy(() -> ticketRepository.saveAndFlush(ticket("t-1", "c-1", 2, type.getId())))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void ticketViewOrdersByPriorityThenRecentAndFilters() {
        TicketType refund = type("t-1", "Hoàn tiền");
        TicketType bug = type("t-1", "Báo lỗi");
        Instant base = Instant.parse("2026-11-02T03:00:00Z");
        Object[][] rows = {
                {"c-low", TicketPriority.LOW, TicketStatus.SUBMITTED, refund, 50},
                {"c-normal-old", TicketPriority.NORMAL, TicketStatus.IN_PROGRESS, refund, 10},
                {"c-normal-new", TicketPriority.NORMAL, TicketStatus.WAITING_ON_CUSTOMER, bug, 40},
                {"c-urgent", TicketPriority.URGENT, TicketStatus.SUBMITTED, bug, 0},
                {"c-high", TicketPriority.HIGH, TicketStatus.IN_PROGRESS, refund, 5},
                {"c-done", TicketPriority.URGENT, TicketStatus.RESOLVED, refund, 60},
        };
        long number = 1;
        for (Object[] row : rows) {
            Ticket t = ticket("t-1", (String) row[0], number++, ((TicketType) row[3]).getId());
            t.setPriority((TicketPriority) row[1]);
            t.setStatus((TicketStatus) row[2]);
            t.setUpdatedAt(base.plusSeconds(60L * (Integer) row[4]));
            ticketRepository.save(t);
        }
        ticketRepository.save(ticket("t-2", "c-other-tenant", 1, type("t-2", "Refund").getId()));
        entityManager.flush();

        List<TicketStatus> open = List.of(TicketStatus.SUBMITTED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_ON_CUSTOMER);
        var page = ticketRepository.findConversationIds("t-1", open, null, null, PageRequest.of(0, 3));
        assertThat(page.getContent()).containsExactly("c-urgent", "c-high", "c-normal-new");
        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(ticketRepository.findConversationIds("t-1", open, null, null, PageRequest.of(1, 3)).getContent())
                .containsExactly("c-normal-old", "c-low");

        assertThat(ticketRepository.findConversationIds("t-1", open, refund.getId(), null, PageRequest.of(0, 10)).getContent())
                .containsExactly("c-high", "c-normal-old", "c-low");
        assertThat(ticketRepository.findConversationIds("t-1", open, null, TicketPriority.NORMAL, PageRequest.of(0, 10)).getContent())
                .containsExactly("c-normal-new", "c-normal-old");
        assertThat(ticketRepository.findConversationIds("t-1", List.of(TicketStatus.RESOLVED), null, null, PageRequest.of(0, 10)).getContent())
                .containsExactly("c-done");
        assertThat(ticketRepository.countByTenantIdAndStatusIn("t-1", open)).isEqualTo(5);
        assertThat(ticketRepository.findByConversationIdIn(List.of("c-low", "c-done", "c-missing")))
                .extracting(Ticket::getConversationId).containsExactlyInAnyOrder("c-low", "c-done");
    }

    @Test
    void duplicateTypeNameIsCaseInsensitivePerTenant() {
        TicketType type = type("t-1", "Hoàn tiền");

        assertThat(typeRepository.existsDuplicateName("t-1", "HOÀN TIỀN", null)).isTrue();
        assertThat(typeRepository.existsDuplicateName("t-1", "hoàn tiền", type.getId())).isFalse();
        assertThat(typeRepository.existsDuplicateName("t-2", "Hoàn tiền", null)).isFalse();
        type("t-1", "báo lỗi");
        assertThat(typeRepository.findAllForTenant("t-1")).extracting(TicketType::getName)
                .containsExactly("báo lỗi", "Hoàn tiền");
    }
}
