package iuh.fit.conversationservice.service.report;

public record ReportViewer(String memberId, boolean canViewReports, boolean canExportCsv) {
}
