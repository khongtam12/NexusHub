package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.service.access.MemberPermissionResolver;
import iuh.fit.conversationservice.service.access.MemberPermissions;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReportAccessService {

    static final String VIEW_REPORTS = "reports:access";
    static final String EXPORT_CSV = "reports:export_csv";
    private static final String REPORTS_MODULE = "reports";

    private final MemberPermissionResolver memberPermissionResolver;
    private final PlanEntitlementGuard planEntitlementGuard;

    public ReportViewer requireReports(String tenantId, String userId) {
        ReportViewer viewer = resolve(tenantId, userId);
        if (!viewer.canViewReports()) {
            throw denied();
        }
        return viewer;
    }

    public ReportViewer requireCsvExport(String tenantId, String userId) {
        ReportViewer viewer = resolve(tenantId, userId);
        if (!viewer.canExportCsv()) {
            throw denied();
        }
        return viewer;
    }

    public ReportViewer resolve(String tenantId, String userId) {
        planEntitlementGuard.requireFeature(tenantId, "REPORTING");
        MemberPermissions member = memberPermissionResolver.resolve(tenantId, userId)
                .orElseThrow(ReportAccessService::denied);
        boolean canView = member.allows(REPORTS_MODULE, VIEW_REPORTS);
        boolean canExport = canView && member.allows(REPORTS_MODULE, EXPORT_CSV);
        return new ReportViewer(member.memberId(), canView, canExport);
    }

    private static AppException denied() {
        return new AppException(ErrorCode.REPORT_ACCESS_DENIED);
    }
}
