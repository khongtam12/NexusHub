package iuh.fit.conversationservice.outbound.controller;

import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.PageResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.dto.AudiencePreviewRequest;
import iuh.fit.conversationservice.outbound.dto.AudiencePreviewResponse;
import iuh.fit.conversationservice.outbound.dto.CampaignRecipientResponse;
import iuh.fit.conversationservice.outbound.dto.CampaignRequest;
import iuh.fit.conversationservice.outbound.dto.CampaignResponse;
import iuh.fit.conversationservice.outbound.dto.ScheduleCampaignRequest;
import iuh.fit.conversationservice.outbound.dto.TestSendRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.outbound.service.OutboundAccessService;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignService;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;

@RestController
@RequestMapping("/api/v1/outbound/campaigns")
@RequiredArgsConstructor
public class OutboundCampaignController {

    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String USER_HEADER = "X-User-Id";

    private final OutboundCampaignService campaignService;
    private final OutboundAccessService accessService;
    private final PlanEntitlementGuard planEntitlementGuard;

    @GetMapping
    public ApiResponse<PageResponse<CampaignResponse>> list(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestParam(required = false) CampaignStatus status,
            @RequestParam(required = false) CampaignChannel channel,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        requireOutbound(tenantId);
        return ApiResponse.success(campaignService.list(tenantId, status, channel, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<CampaignResponse> get(@RequestHeader(TENANT_HEADER) String tenantId, @PathVariable String id) {
        requireOutbound(tenantId);
        return ApiResponse.success(campaignService.get(tenantId, id));
    }

    @GetMapping("/{id}/recipients")
    public ApiResponse<PageResponse<CampaignRecipientResponse>> recipients(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id,
            @RequestParam(required = false) RecipientStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        requireOutbound(tenantId);
        return ApiResponse.success(campaignService.recipients(tenantId, id, status, page, size));
    }

    @GetMapping("/{id}/recipients.csv")
    public ResponseEntity<byte[]> exportRecipients(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestParam(required = false) String tz) {
        accessService.requireExport(tenantId, userId);
        ZoneId zone = zone(tz);
        byte[] body = campaignService.exportRecipientsCsv(tenantId, id, zone);
        String fileName = "campaign-" + id + "-recipients-" + LocalDate.now(zone) + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(body);
    }

    @PostMapping
    public ApiResponse<CampaignResponse> create(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody CampaignRequest request) {
        accessService.requireManageForChannel(tenantId, userId, request.getChannel());
        return ApiResponse.created(campaignService.create(tenantId, userId, request));
    }

    @PutMapping("/{id}")
    public ApiResponse<CampaignResponse> update(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody CampaignRequest request) {
        accessService.requireManageForChannel(tenantId, userId, request.getChannel());
        return ApiResponse.success(campaignService.update(tenantId, id, request));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        accessService.requireManage(tenantId, userId);
        campaignService.delete(tenantId, id);
        return ApiResponse.noContent();
    }

    @PostMapping("/audience-preview")
    public ApiResponse<AudiencePreviewResponse> preview(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @RequestBody AudiencePreviewRequest request) {
        accessService.requireManageForChannel(tenantId, userId, request.getChannel());
        return ApiResponse.success(campaignService.preview(tenantId, request));
    }

    @PostMapping("/{id}/test")
    public ApiResponse<Void> sendTest(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody TestSendRequest request) {
        accessService.requireManage(tenantId, userId);
        accessService.requireSendEmail(tenantId, userId);
        campaignService.sendTest(tenantId, id, request);
        return ApiResponse.noContent();
    }

    @PostMapping("/{id}/schedule")
    public ApiResponse<CampaignResponse> schedule(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id,
            @RequestBody(required = false) ScheduleCampaignRequest request) {
        CampaignResponse existing = campaignService.get(tenantId, id);
        accessService.requireManageForChannel(tenantId, userId, existing.getChannel());
        return ApiResponse.success(campaignService.schedule(tenantId, id, request));
    }

    @PostMapping("/{id}/cancel")
    public ApiResponse<CampaignResponse> cancel(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        CampaignResponse existing = campaignService.get(tenantId, id);
        accessService.requireManageForChannel(tenantId, userId, existing.getChannel());
        return ApiResponse.success(campaignService.cancel(tenantId, id));
    }

    @PostMapping("/{id}/unschedule")
    public ApiResponse<CampaignResponse> unschedule(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        accessService.requireManage(tenantId, userId);
        return ApiResponse.success(campaignService.unschedule(tenantId, id));
    }

    @PostMapping("/{id}/duplicate")
    public ApiResponse<CampaignResponse> duplicate(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(USER_HEADER) String userId,
            @PathVariable String id) {
        accessService.requireManage(tenantId, userId);
        return ApiResponse.created(campaignService.duplicate(tenantId, userId, id));
    }

    private static ZoneId zone(String tz) {
        if (tz == null || tz.isBlank()) {
            return ZoneId.of("UTC");
        }
        try {
            return ZoneId.of(tz.trim());
        } catch (DateTimeException e) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private void requireOutbound(String tenantId) {
        planEntitlementGuard.requireFeature(tenantId, "OUTBOUND");
    }
}
