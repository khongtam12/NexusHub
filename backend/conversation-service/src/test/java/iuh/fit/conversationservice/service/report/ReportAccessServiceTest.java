package iuh.fit.conversationservice.service.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportAccessServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";
    private static final String DEFAULT_AGENT_PERMISSIONS =
            "{\"conversation_access\":{\"access\":\"ALL_CONVERSATIONS\"},\"inbox\":{\"access\":\"ALL\"}}";

    private MembershipClient membershipClient;
    private PlanEntitlementGuard planEntitlementGuard;
    private ReportAccessService service;

    @BeforeEach
    void setUp() {
        membershipClient = mock(MembershipClient.class);
        planEntitlementGuard = mock(PlanEntitlementGuard.class);
        service = new ReportAccessService(
                new MemberPermissionResolver(membershipClient, new ObjectMapper()),
                planEntitlementGuard);
    }

    private void member(String role, String permissionsJson) {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenReturn(Map.of("id", "member-1", "role", role));
        when(membershipClient.getMemberPermissionsJson(TENANT, USER)).thenReturn(permissionsJson);
    }

    private static void assertDenied(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REPORT_ACCESS_DENIED));
    }

    @Test
    void ownerCanViewAndExport() {
        member("OWNER", "{}");

        ReportViewer viewer = service.requireReports(TENANT, USER);

        assertThat(viewer.memberId()).isEqualTo("member-1");
        assertThat(viewer.canExportCsv()).isTrue();
    }

    @Test
    void adminWithoutReportsModuleCanViewAndExport() {
        member("ADMIN", DEFAULT_AGENT_PERMISSIONS);

        ReportViewer viewer = service.requireReports(TENANT, USER);

        assertThat(viewer.canViewReports()).isTrue();
        assertThat(viewer.canExportCsv()).isTrue();
    }

    @Test
    void adminWithReportsTurnedOffIsDenied() {
        member("ADMIN", "{\"reports\":{\"access\":\"NONE\"}}");

        assertDenied(() -> service.requireReports(TENANT, USER));
    }

    @Test
    void agentWithDefaultPermissionsIsDeniedButStillResolvesAsMember() {
        member("AGENT", DEFAULT_AGENT_PERMISSIONS);

        assertDenied(() -> service.requireReports(TENANT, USER));
        ReportViewer viewer = service.resolve(TENANT, USER);
        assertThat(viewer.memberId()).isEqualTo("member-1");
        assertThat(viewer.canViewReports()).isFalse();
    }

    @Test
    void reportsAllGrantsViewAndExport() {
        member("CUSTOM", "{\"reports\":{\"access\":\"ALL\"}}");

        ReportViewer viewer = service.requireReports(TENANT, USER);

        assertThat(viewer.canExportCsv()).isTrue();
    }

    @Test
    void someWithOnlyAccessGrantsViewWithoutExport() {
        member("CUSTOM", "{\"reports\":{\"access\":\"SOME\",\"granted\":[\"reports:access\"]}}");

        ReportViewer viewer = service.requireReports(TENANT, USER);

        assertThat(viewer.canViewReports()).isTrue();
        assertThat(viewer.canExportCsv()).isFalse();
    }

    @Test
    void csvExportRequiresExportPermission() {
        member("CUSTOM", "{\"reports\":{\"access\":\"SOME\",\"granted\":[\"reports:access\"]}}");

        assertDenied(() -> service.requireCsvExport(TENANT, USER));
    }

    @Test
    void csvExportAllowedWithAccessAndExport() {
        member("CUSTOM", "{\"reports\":{\"access\":\"SOME\",\"granted\":[\"reports:access\",\"reports:export_csv\"]}}");

        assertThat(service.requireCsvExport(TENANT, USER).canExportCsv()).isTrue();
    }

    @Test
    void exportWithoutAccessDoesNotGrantAnything() {
        member("CUSTOM", "{\"reports\":{\"access\":\"SOME\",\"granted\":[\"reports:export_csv\"]}}");

        ReportViewer viewer = service.resolve(TENANT, USER);

        assertThat(viewer.canViewReports()).isFalse();
        assertThat(viewer.canExportCsv()).isFalse();
    }

    @Test
    void nonMemberIsDenied() {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenReturn(null);
        when(membershipClient.getMemberPermissionsJson(TENANT, USER)).thenReturn("{}");

        assertDenied(() -> service.resolve(TENANT, USER));
    }

    @Test
    void membershipFailureIsDenied() {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenThrow(new RuntimeException("down"));

        assertDenied(() -> service.resolve(TENANT, USER));
    }

    @Test
    void malformedPermissionsFallBackToRoleOnly() {
        member("AGENT", "not-json");

        assertThat(service.resolve(TENANT, USER).canViewReports()).isFalse();
    }

    @Test
    void missingHeadersAreDenied() {
        assertDenied(() -> service.resolve(null, USER));
        assertDenied(() -> service.resolve(TENANT, " "));
    }
}
