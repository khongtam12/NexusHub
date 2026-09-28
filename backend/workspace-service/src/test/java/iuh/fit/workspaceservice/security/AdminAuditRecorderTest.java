package iuh.fit.workspaceservice.security;

import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.dto.internal.AuditLogRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ghi audit log thất bại phải làm hỏng toàn bộ thao tác nghiệp vụ đang gọi nó — recorder không
 * được catch-and-continue, phải ném lại để @Transactional của service gọi nó cuộn lại.
 */
class AdminAuditRecorderTest {

    private static final AdminActor ACTOR =
            new AdminActor("user-1", "super@nexushub.test", AdminSystemRole.SUPER_ADMIN);

    @Test
    void sendsCorrectAuditPayloadOnSuccess() {
        CapturingAdminAuditClient client = new CapturingAdminAuditClient(null);
        AdminAuditRecorder recorder = new AdminAuditRecorder(client);

        recorder.record(ACTOR, TenantAdminAction.SUSPEND_TENANT, "tenant-123",
                "ACTIVE", "SUSPENDED", "vi pham dieu khoan");

        assertThat(client.captured).isNotNull();
        assertThat(client.captured.actorUserId()).isEqualTo("user-1");
        assertThat(client.captured.actorRole()).isEqualTo(AdminSystemRole.SUPER_ADMIN);
        assertThat(client.captured.action()).isEqualTo(TenantAdminAction.SUSPEND_TENANT);
        assertThat(client.captured.targetType()).isEqualTo("TENANT");
        assertThat(client.captured.targetId()).isEqualTo("tenant-123");
        assertThat(client.captured.valueBefore()).isEqualTo("ACTIVE");
        assertThat(client.captured.valueAfter()).isEqualTo("SUSPENDED");
        assertThat(client.captured.outcome()).isEqualTo("SUCCESS");
    }

    @Test
    void propagatesFailureSoCallerTransactionRollsBack() {
        CapturingAdminAuditClient client =
                new CapturingAdminAuditClient(new RuntimeException("identity-service unreachable"));
        AdminAuditRecorder recorder = new AdminAuditRecorder(client);

        assertThatThrownBy(() -> recorder.record(ACTOR, TenantAdminAction.DELETE_TENANT, "tenant-123",
                "ACTIVE", "DELETING", "yeu cau khach hang"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tenant-123");
    }

    private static final class CapturingAdminAuditClient implements AdminAuditClient {
        private final RuntimeException failure;
        private AuditLogRequest captured;

        private CapturingAdminAuditClient(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public void recordAuditLog(AuditLogRequest request) {
            if (failure != null) {
                throw failure;
            }
            this.captured = request;
        }
    }
}
