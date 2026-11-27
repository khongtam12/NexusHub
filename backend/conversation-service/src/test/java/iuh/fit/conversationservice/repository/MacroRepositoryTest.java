package iuh.fit.conversationservice.repository;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import iuh.fit.conversationservice.dto.common.MacroActionDto;
import iuh.fit.conversationservice.model.Macro;
import iuh.fit.conversationservice.model.MacroActionType;
import iuh.fit.conversationservice.model.MacroVisibility;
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
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Chạy trên Postgres thật (embedded) để kiểm tra những thứ unit test không bắt được:
 * cột jsonb, bảng @ElementCollection và các câu JPQL tự viết.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class MacroRepositoryTest {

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
    private MacroRepository repository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void persistsActionsAsJsonbAndInboxScope() {
        var a = iuh.fit.conversationservice.model.TeamInbox.builder().tenantId(TENANT).name("A").build();
        var b = iuh.fit.conversationservice.model.TeamInbox.builder().tenantId(TENANT).name("B").build();
        entityManager.persist(a);
        entityManager.persist(b);
        Macro saved = repository.save(Macro.builder()
                .tenantId(TENANT)
                .name("Refund")
                .body("Chào {{customer_name|bạn}}")
                .visibility(MacroVisibility.SHARED)
                .actions(List.of(
                        MacroActionDto.builder().type(MacroActionType.ADD_TAG).params(Map.of("tagId", "t1")).build(),
                        MacroActionDto.builder().type(MacroActionType.SET_STATUS).params(Map.of("status", "RESOLVED")).build()))
                .inboxes(new LinkedHashSet<>(List.of(a, b)))
                .build());
        flushAndClear();

        Macro loaded = repository.findByIdAndTenantId(saved.getId(), TENANT).orElseThrow();

        assertThat(loaded.getActions()).extracting(MacroActionDto::getType)
                .containsExactly(MacroActionType.ADD_TAG, MacroActionType.SET_STATUS);
        assertThat(loaded.getActions().get(0).getParams()).containsEntry("tagId", "t1");
        assertThat(loaded.getInboxIds()).containsExactlyInAnyOrder(a.getId(), b.getId());
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(repository.findByIdAndTenantId(saved.getId(), "other-tenant")).isEmpty();
    }

    @Test
    void findAccessibleReturnsSharedAndOwnPersonalSortedByName() {
        save("beta shared", MacroVisibility.SHARED, null, TENANT);
        save("Alpha mine", MacroVisibility.PERSONAL, "user-1", TENANT);
        save("Gamma theirs", MacroVisibility.PERSONAL, "user-2", TENANT);
        save("Delta other tenant", MacroVisibility.SHARED, null, "tenant-2");
        flushAndClear();

        assertThat(repository.findAccessible(TENANT, "user-1"))
                .extracting(Macro::getName)
                .containsExactly("Alpha mine", "beta shared");
    }

    @Test
    void duplicateNameCheckIsCaseInsensitiveAndScoped() {
        Macro shared = save("Greeting", MacroVisibility.SHARED, null, TENANT);
        save("Greeting", MacroVisibility.PERSONAL, "user-1", TENANT);
        flushAndClear();

        // shared: trùng không phân biệt hoa thường
        assertThat(repository.existsDuplicateName(TENANT, MacroVisibility.SHARED, null, "greeting", null)).isTrue();
        // loại trừ chính nó khi update
        assertThat(repository.existsDuplicateName(TENANT, MacroVisibility.SHARED, null, "GREETING", shared.getId())).isFalse();
        // personal: chỉ trùng trong phạm vi chủ sở hữu
        assertThat(repository.existsDuplicateName(TENANT, MacroVisibility.PERSONAL, "user-1", "greeting", null)).isTrue();
        assertThat(repository.existsDuplicateName(TENANT, MacroVisibility.PERSONAL, "user-2", "greeting", null)).isFalse();
        // tenant khác
        assertThat(repository.existsDuplicateName("tenant-2", MacroVisibility.SHARED, null, "greeting", null)).isFalse();
    }

    @Test
    void incrementUsageUpdatesCounterAndTimestamp() {
        Macro macro = save("Counter", MacroVisibility.SHARED, null, TENANT);
        flushAndClear();
        LocalDateTime usedAt = LocalDateTime.of(2026, 11, 6, 10, 0);

        assertThat(repository.incrementUsage(macro.getId(), usedAt)).isEqualTo(1);
        repository.incrementUsage(macro.getId(), usedAt);
        flushAndClear();

        Macro loaded = repository.findById(macro.getId()).orElseThrow();
        assertThat(loaded.getUsageCount()).isEqualTo(2);
        assertThat(loaded.getLastUsedAt()).isEqualTo(usedAt);
    }

    private Macro save(String name, MacroVisibility visibility, String ownerId, String tenantId) {
        return repository.save(Macro.builder()
                .tenantId(tenantId)
                .name(name)
                .body("body")
                .visibility(visibility)
                .ownerId(ownerId)
                .build());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
