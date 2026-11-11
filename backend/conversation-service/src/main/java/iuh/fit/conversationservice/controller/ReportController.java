package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.request.ReportQueryParams;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.report.OutboundReportResponse;
import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportAutomationResponse;
import iuh.fit.conversationservice.dto.response.report.ReportBusyHoursResponse;
import iuh.fit.conversationservice.dto.response.report.ReportOverviewResponse;
import iuh.fit.conversationservice.dto.response.report.ReportResponseTimesResponse;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import iuh.fit.conversationservice.outbound.service.OutboundReportService;
import iuh.fit.conversationservice.service.report.ReportAccessService;
import iuh.fit.conversationservice.service.report.ReportCsvWriter;
import iuh.fit.conversationservice.service.report.ReportFilter;
import iuh.fit.conversationservice.service.report.ReportService;
import iuh.fit.conversationservice.service.report.ReportViewer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final ReportAccessService reportAccessService;
    private final OutboundReportService outboundReportService;

    @GetMapping("/api/v1/reports/overview")
    public ApiResponse<ReportOverviewResponse> overview(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.overview(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/volume")
    public ApiResponse<ReportVolumeResponse> volume(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.volume(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/automation")
    public ApiResponse<ReportAutomationResponse> automation(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.automation(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/response-times")
    public ApiResponse<ReportResponseTimesResponse> responseTimes(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.responseTimes(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/agents")
    public ApiResponse<List<ReportAgentPerformance>> agents(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.agents(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/busy-hours")
    public ApiResponse<ReportBusyHoursResponse> busyHours(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(reportService.busyHours(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/agents.csv")
    public ResponseEntity<byte[]> agentsCsv(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireCsvExport(tenantId, userId);
        ReportFilter filter = filter(tenantId, params);
        return csv("agents", filter, ReportCsvWriter.agents(reportService.agents(filter)));
    }

    @GetMapping("/api/v1/reports/volume.csv")
    public ResponseEntity<byte[]> volumeCsv(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireCsvExport(tenantId, userId);
        ReportFilter filter = filter(tenantId, params);
        return csv("volume", filter, ReportCsvWriter.volume(reportService.volume(filter)));
    }

    @GetMapping("/api/v1/reports/outbound")
    public ApiResponse<OutboundReportResponse> outbound(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireReports(tenantId, userId);
        return ApiResponse.success(outboundReportService.report(filter(tenantId, params)));
    }

    @GetMapping("/api/v1/reports/outbound.csv")
    public ResponseEntity<byte[]> outboundCsv(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        reportAccessService.requireCsvExport(tenantId, userId);
        ReportFilter filter = filter(tenantId, params);
        OutboundReportResponse report = outboundReportService.report(filter);
        return csv("outbound", filter, ReportCsvWriter.outbound(report.getCampaigns(), filter.zone()));
    }

    @GetMapping("/api/v1/conversations/me/performance")
    public ApiResponse<ReportAgentPerformance> myPerformance(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @ModelAttribute ReportQueryParams params) {
        ReportViewer viewer = reportAccessService.resolve(tenantId, userId);
        ReportFilter filter = filter(tenantId, params).forAgent(viewer.memberId());
        return ApiResponse.success(reportService.agentPerformance(filter));
    }

    private static ResponseEntity<byte[]> csv(String name, ReportFilter filter, byte[] body) {
        String fileName = "report-" + name + "-" + filter.fromDate() + "-to-" + filter.toDate() + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(body);
    }

    private static ReportFilter filter(String tenantId, ReportQueryParams params) {
        return ReportFilter.of(tenantId, params.getFrom(), params.getTo(), params.getTz(),
                params.getInboxId(), params.getChannelType(), params.getAgentId());
    }
}
