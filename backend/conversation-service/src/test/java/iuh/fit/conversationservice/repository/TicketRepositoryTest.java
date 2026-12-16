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

        @Autowired
        private org.springframework.jdbc.core.JdbcTemplate jdbc;
        @Autowired
        private org.springframework.transaction.PlatformTransactionManager transactions;
        @Autowired
        private FinTicketDefaultRepository finTicketDefaultRepository;
        @Autowired
        private FinActionReceiptRepository finActionReceiptRepository;

        @Test
        void finWritesOnceAndChecksOwnershipBeforeReturningReceipt() throws Exception {
                // 001 installs this prerequisite on deployed databases; Hibernate's test schema
                // doesn't.
                jdbc.execute("alter table ticket_types add constraint uq_ticket_types_tenant_key unique (tenant_id,id)");
                jdbc.execute(java.nio.file.Files.readString(java.nio.file.Path.of("db/002_fin_ticket_action.sql"))
                                .replace("BEGIN;", "").replace("COMMIT;", ""));
                var type = typeRepository.saveAndFlush(TicketType.builder().tenantId("acme").name("Fin").build());
                finTicketDefaultRepository.saveAndFlush(iuh.fit.conversationservice.model.FinTicketDefault.builder()
                                .tenantId("acme").typeId(type.getId()).build());
                jdbc.update("insert into conversations(id,tenant_id,contact_id,status,version,unread_count) values ('chat','acme','customer','BOT_HANDLED',0,0)");
                var events = org.mockito.Mockito.mock(iuh.fit.conversationservice.service.TicketPresenter.class);
                var writer = new iuh.fit.conversationservice.service.FinTicketWriter(jdbc, counterRepository,
                                ticketRepository,
                                typeRepository, finTicketDefaultRepository, finActionReceiptRepository,
                                new iuh.fit.conversationservice.service.TicketFieldValidator(), events);
                var id = java.util.UUID.randomUUID();
                assertThat(writer.ready("acme", "chat", "customer")).isEmpty();
                var first = writer.create("acme", "chat", "customer", id, "Hỗ trợ");
                assertThat(first.created()).isTrue();
                assertThat(writer.ready("acme", "chat", "customer"))
                                .contains(new iuh.fit.conversationservice.service.FinTicketWriter.Receipt(
                                                first.ticketNumber(), first.status(), false));
                assertThat(writer.create("acme", "chat", "customer", id, " Hỗ trợ ")).isEqualTo(first);
                assertThatThrownBy(() -> writer.create("acme", "chat", "customer", id, "Changed"))
                                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                                                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(409));
                jdbc.update("insert into conversations(id,tenant_id,contact_id,status,version,unread_count) values ('fin-other','acme','customer','BOT_HANDLED',0,0)");
                assertThatThrownBy(() -> writer.create("acme", "fin-other", "customer", id, "Hỗ trợ"))
                                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                                                ex -> assertThat(ex.getStatusCode().value()).isEqualTo(409));
                assertThat(ticketRepository.findByConversationId("fin-other")).isEmpty();
                var other = writer.create("acme", "chat", "customer", java.util.UUID.randomUUID(), "Other");
                assertThat(other.created()).isFalse();
                assertThat(other.ticketNumber()).isEqualTo(first.ticketNumber());
                org.mockito.Mockito.verify(events).publish(org.mockito.ArgumentMatchers.any());
                assertThatThrownBy(() -> writer.create("acme", "chat", "stranger", id, "A"))
                                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
                jdbc.update("update conversations set status='AGENT_HANDLED' where id='chat'");
                assertThatThrownBy(() -> writer.create("acme", "chat", "customer", id, "A"))
                                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);

                // Independent committed transactions on the embedded DB, not two calls sharing
                // a test transaction.
                jdbc.update("insert into conversations(id,tenant_id,contact_id,status,version,unread_count) values ('race','acme','customer','BOT_HANDLED',0,0)");
                org.springframework.test.context.transaction.TestTransaction.flagForCommit();
                org.springframework.test.context.transaction.TestTransaction.end();
                assertThatThrownBy(() -> jdbc.update("insert into fin_ticket_defaults values (?,?)", "other-tenant",
                                type.getId()))
                                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
                var start = new java.util.concurrent.CyclicBarrier(2);
                var tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
                try {
                        java.util.concurrent.Callable<iuh.fit.conversationservice.service.FinTicketWriter.Receipt> call = () -> {
                                start.await(5, java.util.concurrent.TimeUnit.SECONDS);
                                return tx.execute(s -> writer.create("acme", "race", "customer",
                                                java.util.UUID.randomUUID(), "Race"));
                        };
                        var a = pool.submit(call);
                        var b = pool.submit(call);
                        var left = a.get(10, java.util.concurrent.TimeUnit.SECONDS);
                        var right = b.get(10, java.util.concurrent.TimeUnit.SECONDS);
                        assertThat(left.created()).isNotEqualTo(right.created());
                        assertThat(left.ticketNumber()).isEqualTo(right.ticketNumber());
                        org.mockito.Mockito.verify(events, org.mockito.Mockito.times(2))
                                        .publish(org.mockito.ArgumentMatchers.any());
                } finally {
                        pool.shutdownNow();
                }
        }

        @Test
        void finReadsOnlyTheCurrentContactsTicket() {
                var endpoint = new iuh.fit.conversationservice.controller.InternalTicketStatusController(jdbc,
                                "test-only");
                var type = type("a", "Support");
                ticketRepository.saveAndFlush(ticket("a", "chat", 7, type.getId()));
                jdbc.update("update conversations set contact_id=? where id=?", "alice", "chat");
                jdbc.update("insert into conversations(id,tenant_id,contact_id,version,unread_count) values ('empty','a','alice',0,0)");
                assertThat(endpoint.read("test-only", "a", "chat", "alice").getBody().ticketNumber()).isEqualTo(7);
                assertThat(endpoint.read("test-only", "a", "empty", "alice").getStatusCode().value()).isEqualTo(204);
                assertThat(endpoint.read("test-only", "a", "chat", "bob").getStatusCode().value()).isEqualTo(404);
                assertThat(endpoint.read("test-only", "b", "chat", "alice").getStatusCode().value()).isEqualTo(404);
                assertThat(endpoint.read("", "a", "chat", "alice").getStatusCode().value()).isEqualTo(403);
        }

        @Test
        void copilotReadsOnlyAuthorizedStaffProjection() {
                var members = org.mockito.Mockito
                                .mock(iuh.fit.conversationservice.service.access.MemberPermissionResolver.class);
                var endpoint = new iuh.fit.conversationservice.controller.CopilotTicketController(
                                new iuh.fit.conversationservice.service.CopilotTicketService(
                                                members,
                                                new iuh.fit.conversationservice.repository.CopilotTicketQueryRepository(
                                                                jdbc)));
                var perms = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
                perms.putObject("copilot").put("access", "ALL");
                var scope = perms.putObject("conversation_access").put("access", "ASSIGNED_TO_THEM_ONLY");
                var member = new iuh.fit.conversationservice.service.access.MemberPermissions("agent-1", "AGENT",
                                perms);
                org.mockito.Mockito.when(members.resolveActive("a", "user")).thenReturn(java.util.Optional.of(member));
                var type = type("a", "Support");
                var saved = ticketRepository.saveAndFlush(ticket("a", "staff-chat", 7, type.getId()));
                jdbc.update("update conversations set assigned_agent_id=? where id=?", "agent-1", "staff-chat");
                assertThat(endpoint.read("a", "user", "staff-chat").getBody().number()).isEqualTo(7);
                assertThat(endpoint.read("a", "user", "staff-chat").getBody().id()).isEqualTo(saved.getId());
                assertThat(endpoint.read("a", "other", "staff-chat").getStatusCode().value()).isEqualTo(403);
                jdbc.update("update conversations set assigned_agent_id=? where id=?", "agent-2", "staff-chat");
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(404);
                scope.put("access", "MENTIONS_OR_URL_ONLY");
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(404);
                jdbc.update("""
                                insert into conversation_mentions(id,tenant_id,conversation_id,message_id,mentioned_agent_id,is_internal,is_read,created_at,updated_at)
                                values ('mention','a','staff-chat','message','agent-1',true,false,now(),now())
                                """);
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(200);
                jdbc.update("update conversation_mentions set mentioned_agent_id='user' where id='mention'");
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(200);
                jdbc.update("update conversation_mentions set tenant_id='b' where id='mention'");
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(404);
                scope.put("access", "ALL_CONVERSATIONS");
                jdbc.update("insert into conversations(id,tenant_id,version,unread_count) values ('foreign','b',0,0),('empty','a',0,0)");
                assertThat(endpoint.read("a", "user", "foreign").getStatusCode().value()).isEqualTo(404);
                assertThat(endpoint.read("a", "user", "empty").getStatusCode().value()).isEqualTo(204);
                perms.putObject("copilot").put("access", "OFF");
                assertThat(endpoint.read("a", "user", "staff-chat").getStatusCode().value()).isEqualTo(403);
        }

        @Test
        void copilotMyListIsScopedToViewerEvenWhenOtherChatIsVisible() {
                var members = org.mockito.Mockito
                                .mock(iuh.fit.conversationservice.service.access.MemberPermissionResolver.class);
                var endpoint = new iuh.fit.conversationservice.controller.CopilotTicketController(
                                new iuh.fit.conversationservice.service.CopilotTicketService(
                                                members,
                                                new iuh.fit.conversationservice.repository.CopilotTicketQueryRepository(
                                                                jdbc)));
                var perms = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
                perms.putObject("copilot").put("access", "INCLUDED_USAGE");
                var scope = perms.putObject("conversation_access").put("access", "ALL_CONVERSATIONS");
                var inbox = perms.putObject("inbox").put("access", "SOME");
                inbox.putArray("granted").add("inbox:view_assigned_to_me");
                var member = new iuh.fit.conversationservice.service.access.MemberPermissions("member-b", "AGENT",
                                perms);
                org.mockito.Mockito.when(members.resolveActive("tenant", "user-b"))
                                .thenReturn(java.util.Optional.of(member));
                assertThat(endpoint.mine("tenant", "user-b").getBody().totalCount()).isZero();
                var type = type("tenant", "Support");
                for (int i = 1; i <= 8; i++) {
                        var ticket = ticket("tenant", "chat-" + i, i, type.getId());
                        if (i == 8)
                                ticket.setStatus(TicketStatus.RESOLVED);
                        ticketRepository.saveAndFlush(ticket);
                        jdbc.update("update conversations set assigned_agent_id=? where id=?",
                                        i == 7 ? "agent-a" : i % 2 == 0 ? "member-b" : "user-b", "chat-" + i);
                }
                ticketRepository.saveAndFlush(
                                ticket("foreign", "another-chat", 42, type("foreign", "Support").getId()));
                jdbc.update("update conversations set assigned_agent_id='user-b' where id='another-chat'");
                assertThat(endpoint.read("tenant", "user-b", "chat-7").getBody().number()).isEqualTo(7);
                var list = endpoint.mine("tenant", "user-b").getBody();
                assertThat(list.totalCount()).isEqualTo(6);
                assertThat(list.items()).extracting(it -> it.number()).containsExactly(6L, 5L, 4L, 3L, 2L);
                scope.put("access", "ASSIGNED_TO_THEIR_TEAMS_ONLY");
                assertThat(endpoint.mine("tenant", "user-b").getBody().totalCount()).isEqualTo(6);
                scope.put("access", "MENTIONS_OR_URL_ONLY");
                assertThat(endpoint.mine("tenant", "user-b").getStatusCode().value()).isEqualTo(403);
                scope.put("access", "ALL_CONVERSATIONS");
                inbox.put("access", "NONE");
                assertThat(endpoint.mine("tenant", "user-b").getStatusCode().value()).isEqualTo(403);
                assertThat(endpoint.mine("foreign", "user-b").getStatusCode().value()).isEqualTo(403);
        }

        private TicketType type(String tenant, String name) {
                return typeRepository.save(TicketType.builder().tenantId(tenant).name(name)
                                .fields(List.of(TicketFieldDefinition.builder().key("f_1").label("Mã đơn")
                                                .type(TicketFieldType.SELECT).required(true).options(List.of("A", "B"))
                                                .build()))
                                .build());
        }

        private Ticket ticket(String tenant, String conversationId, long number, String typeId) {
                entityManager.createNativeQuery(
                                "insert into conversations(id,tenant_id,unread_count,version) values (:id,:tenant,0,0) on conflict (id) do nothing")
                                .setParameter("id", conversationId).setParameter("tenant", tenant).executeUpdate();
                Map<String, Object> values = new LinkedHashMap<>();
                values.put("f_1", "A");
                values.put("f_2", 12.5);
                values.put("f_3", true);
                Instant now = Instant.parse("2026-11-02T03:00:00Z");
                return Ticket.builder().tenantId(tenant)
                                .conversation(entityManager.getReference(Conversation.class, conversationId))
                                .number(number).type(entityManager.getReference(TicketType.class, typeId))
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
                assertThat(loaded.getFieldValues()).containsEntry("f_1", "A").containsEntry("f_2", 12.5)
                                .containsEntry("f_3", true);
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
                                { "c-low", TicketPriority.LOW, TicketStatus.SUBMITTED, refund, 50 },
                                { "c-normal-old", TicketPriority.NORMAL, TicketStatus.IN_PROGRESS, refund, 10 },
                                { "c-normal-new", TicketPriority.NORMAL, TicketStatus.WAITING_ON_CUSTOMER, bug, 40 },
                                { "c-urgent", TicketPriority.URGENT, TicketStatus.SUBMITTED, bug, 0 },
                                { "c-high", TicketPriority.HIGH, TicketStatus.IN_PROGRESS, refund, 5 },
                                { "c-done", TicketPriority.URGENT, TicketStatus.RESOLVED, refund, 60 },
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

                List<TicketStatus> open = List.of(TicketStatus.SUBMITTED, TicketStatus.IN_PROGRESS,
                                TicketStatus.WAITING_ON_CUSTOMER);
                var page = ticketRepository.findConversationIds("t-1", open, null, null, false, null, PageRequest.of(0, 3));
                assertThat(page.getContent()).containsExactly("c-urgent", "c-high", "c-normal-new");
                assertThat(page.getTotalElements()).isEqualTo(5);
                assertThat(ticketRepository.findConversationIds("t-1", open, null, null, false, null, PageRequest.of(1, 3))
                                .getContent())
                                .containsExactly("c-normal-old", "c-low");

                assertThat(ticketRepository
                                .findConversationIds("t-1", open, refund.getId(), null, false, null, PageRequest.of(0, 10))
                                .getContent())
                                .containsExactly("c-high", "c-normal-old", "c-low");
                assertThat(ticketRepository
                                .findConversationIds("t-1", open, null, TicketPriority.NORMAL, false, null, PageRequest.of(0, 10))
                                .getContent())
                                .containsExactly("c-normal-new", "c-normal-old");
                assertThat(ticketRepository.findConversationIds("t-1", List.of(TicketStatus.RESOLVED), null, null, false, null,
                                PageRequest.of(0, 10)).getContent())
                                .containsExactly("c-done");
                assertThat(ticketRepository.countByTenantIdAndStatusIn("t-1", open)).isEqualTo(5);
                assertThat(ticketRepository.findByConversationIdIn(List.of("c-low", "c-done", "c-missing")))
                                .extracting(Ticket::getConversationId).containsExactlyInAnyOrder("c-low", "c-done");
        }

        @Test
        void ticketViewForTeammatesOnlyShowsTheirInboxes() {
                TicketType type = type("t-1", "Hoàn tiền");
                TeamInbox sales = inbox("Sales");
                TeamInbox billing = inbox("Billing");
                entityManager.persist(TeamInboxMember.builder().tenantId("t-1").inbox(sales).memberId("m-1").build());
                ticketRepository.save(ticket("t-1", "c-sales", 1, type.getId()));
                ticketRepository.save(ticket("t-1", "c-billing", 2, type.getId()));
                ticketRepository.save(ticket("t-1", "c-billing-mine", 3, type.getId()));
                ticketRepository.save(ticket("t-1", "c-no-inbox", 4, type.getId()));
                entityManager.flush();
                jdbc.update("update conversations set inbox_id=? where id=?", sales.getId(), "c-sales");
                jdbc.update("update conversations set inbox_id=? where id in ('c-billing','c-billing-mine')", billing.getId());
                jdbc.update("update conversations set assigned_agent_id='m-1' where id='c-billing-mine'");
                entityManager.clear();

                List<TicketStatus> open = List.of(TicketStatus.SUBMITTED);
                assertThat(ticketRepository.findConversationIds("t-1", open, null, null, true, "m-1",
                                PageRequest.of(0, 10)).getContent())
                                .containsExactlyInAnyOrder("c-sales", "c-billing-mine", "c-no-inbox");
                assertThat(ticketRepository.findConversationIds("t-1", open, null, null, true, null,
                                PageRequest.of(0, 10)).getContent())
                                .containsExactly("c-no-inbox");
                assertThat(ticketRepository.findConversationIds("t-1", open, null, null, false, null,
                                PageRequest.of(0, 10)).getTotalElements())
                                .isEqualTo(4);
                assertThat(ticketRepository.countVisible("t-1", open, true, "m-1")).isEqualTo(3);
                assertThat(ticketRepository.countVisible("t-1", open, false, null)).isEqualTo(4);
        }

        private TeamInbox inbox(String name) {
                TeamInbox inbox = TeamInbox.builder().tenantId("t-1").name(name).build();
                entityManager.persist(inbox);
                return inbox;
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
