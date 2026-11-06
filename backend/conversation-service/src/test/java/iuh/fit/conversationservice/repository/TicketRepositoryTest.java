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
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Chạy trên Postgres thật (embedded): bộ đếm mã ticket, ràng buộc unique, cột jsonb. */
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
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("f_1", "A");
        values.put("f_2", 12.5);
        values.put("f_3", true);
        Instant now = Instant.parse("2026-11-02T03:00:00Z");
        return Ticket.builder().tenantId(tenant).conversationId(conversationId).number(number).typeId(typeId)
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
