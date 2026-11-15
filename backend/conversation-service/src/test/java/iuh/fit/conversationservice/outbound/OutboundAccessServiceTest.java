package iuh.fit.conversationservice.outbound;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.service.OutboundAccessService;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OutboundAccessServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";

    private final MembershipClient membershipClient = mock(MembershipClient.class);
    private final PlanEntitlementGuard planEntitlementGuard = mock(PlanEntitlementGuard.class);
    private final OutboundAccessService service =
            new OutboundAccessService(
                    new MemberPermissionResolver(membershipClient, new ObjectMapper()),
                    planEntitlementGuard);

    private void member(String role, String permissionsJson) {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenReturn(Map.of("id", "member-1", "role", role));
        when(membershipClient.getMemberPermissionsJson(TENANT, USER)).thenReturn(permissionsJson);
    }

    private static void assertDenied(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.OUTBOUND_ACCESS_DENIED));
    }

    @Test
    void ownerAndDefaultAdminCanExportAndManage() {
        member("OWNER", "{\"outbound\":{\"access\":\"NONE\"}}");
        assertThatCode(() -> service.requireExport(TENANT, USER)).doesNotThrowAnyException();

        member("ADMIN", "{}");
        assertThatCode(() -> service.requireExport(TENANT, USER)).doesNotThrowAnyException();
        assertThatCode(() -> service.requireManage(TENANT, USER)).doesNotThrowAnyException();
    }

    @Test
    void bulkMessageGrantDoesNotAllowExport() {
        member("CUSTOM", "{\"outbound\":{\"access\":\"SOME\",\"granted\":[\"outbound:bulk_message\"]}}");

        assertThatCode(() -> service.requireManage(TENANT, USER)).doesNotThrowAnyException();
        assertDenied(() -> service.requireExport(TENANT, USER));
    }

    @Test
    void exportGrantDoesNotAllowManage() {
        member("CUSTOM", "{\"outbound\":{\"access\":\"SOME\",\"granted\":[\"outbound:export_data\"]}}");

        assertThatCode(() -> service.requireExport(TENANT, USER)).doesNotThrowAnyException();
        assertDenied(() -> service.requireManage(TENANT, USER));
    }

    @Test
    void agentNonMemberAndMissingHeadersAreDenied() {
        member("AGENT", "{\"outbound\":{\"access\":\"NONE\"}}");
        assertDenied(() -> service.requireExport(TENANT, USER));

        when(membershipClient.getMemberDetail(TENANT, "stranger")).thenReturn(null);
        assertDenied(() -> service.requireExport(TENANT, "stranger"));

        assertDenied(() -> service.requireExport(TENANT, null));
    }
}
