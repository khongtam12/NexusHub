package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.outbound.controller.OutboundCampaignController;
import iuh.fit.conversationservice.outbound.controller.PublicUnsubscribeController;
import iuh.fit.conversationservice.outbound.dto.CampaignRequest;
import iuh.fit.conversationservice.outbound.dto.CampaignResponse;
import iuh.fit.conversationservice.outbound.dto.UnsubscribeInfoResponse;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.service.CampaignUnsubscribeService;
import iuh.fit.conversationservice.outbound.service.OutboundAccessService;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignService;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({OutboundCampaignController.class, PublicUnsubscribeController.class})
class OutboundControllerTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private OutboundCampaignService campaignService;
    @MockitoBean
    private CampaignUnsubscribeService unsubscribeService;
    @MockitoBean
    private OutboundAccessService accessService;
    @MockitoBean
    private PlanEntitlementGuard planEntitlementGuard;

    @Test
    void recipientExportChecksPermissionAndUsesZone() throws Exception {
        when(campaignService.exportRecipientsCsv("t-1", "camp-1", ZoneId.of("Asia/Ho_Chi_Minh")))
                .thenReturn("csv".getBytes(StandardCharsets.UTF_8));

        mvc.perform(get("/api/v1/outbound/campaigns/camp-1/recipients.csv").param("tz", "Asia/Ho_Chi_Minh")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        startsWith("attachment; filename=\"campaign-camp-1-recipients-")))
                .andExpect(content().string("csv"));

        verify(accessService).requireExport("t-1", "u-1");
    }

    @Test
    void recipientExportWithoutPermissionIsForbiddenAndReadsNothing() throws Exception {
        doThrow(new AppException(ErrorCode.OUTBOUND_ACCESS_DENIED)).when(accessService).requireExport("t-1", "u-2");

        mvc.perform(get("/api/v1/outbound/campaigns/camp-1/recipients.csv")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.OUTBOUND_ACCESS_DENIED.name()));

        verify(campaignService, never()).exportRecipientsCsv(anyString(), anyString(), any());
    }

    @Test
    void recipientExportRejectsUnknownZone() throws Exception {
        mvc.perform(get("/api/v1/outbound/campaigns/camp-1/recipients.csv").param("tz", "Mars/Base")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1"))
                .andExpect(status().isBadRequest());

        verify(campaignService, never()).exportRecipientsCsv(anyString(), anyString(), any());
    }

    @Test
    void createUsesTenantAndUserFromHeaders() throws Exception {
        when(campaignService.create(eq("t-1"), eq("u-1"), any(CampaignRequest.class)))
                .thenReturn(CampaignResponse.builder().id("camp-1").status(CampaignStatus.DRAFT).build());

        mvc.perform(post("/api/v1/outbound/campaigns").header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"BF\",\"channel\":\"EMAIL\",\"channelId\":\"ch\",\"segmentId\":\"s\",\"body\":\"x\"}"))
                .andExpect(jsonPath("$.data.id").value("camp-1"));

        verify(campaignService).create(eq("t-1"), eq("u-1"), any(CampaignRequest.class));
    }

    @Test
    void notEditableCampaignReturnsConflict() throws Exception {
        when(campaignService.schedule(eq("t-1"), eq("camp-1"), any()))
                .thenThrow(new AppException(ErrorCode.CAMPAIGN_NOT_EDITABLE));

        mvc.perform(post("/api/v1/outbound/campaigns/camp-1/schedule").header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CAMPAIGN_NOT_EDITABLE.name()));
    }

    @Test
    void publicUnsubscribeNeedsNoTenantHeader() throws Exception {
        when(unsubscribeService.info("tok"))
                .thenReturn(UnsubscribeInfoResponse.builder().maskedEmail("an***@mail.test").build());

        mvc.perform(get("/api/v1/public/outbound/unsubscribe/tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedEmail").value("an***@mail.test"));
    }

    private static final String CAMPAIGN_JSON =
            "{\"name\":\"BF\",\"channel\":\"EMAIL\",\"channelId\":\"ch\",\"segmentId\":\"s\",\"body\":\"x\"}";

    static Stream<Arguments> writeRequests() {
        String base = "/api/v1/outbound/campaigns";
        return Stream.of(
                Arguments.of("create", post(base).contentType(MediaType.APPLICATION_JSON).content(CAMPAIGN_JSON)),
                Arguments.of("update", put(base + "/camp-1").contentType(MediaType.APPLICATION_JSON).content(CAMPAIGN_JSON)),
                Arguments.of("delete", delete(base + "/camp-1")),
                Arguments.of("preview", post(base + "/audience-preview").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"channel\":\"EMAIL\",\"segmentId\":\"s\"}")),
                Arguments.of("test", post(base + "/camp-1/test").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"me@mail.test\"}")),
                Arguments.of("schedule", post(base + "/camp-1/schedule")),
                Arguments.of("cancel", post(base + "/camp-1/cancel")),
                Arguments.of("unschedule", post(base + "/camp-1/unschedule")),
                Arguments.of("duplicate", post(base + "/camp-1/duplicate")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeRequests")
    void writeWithoutBulkMessageIsForbiddenAndTouchesNothing(String name, MockHttpServletRequestBuilder request)
            throws Exception {
        doThrow(new AppException(ErrorCode.OUTBOUND_ACCESS_DENIED)).when(accessService).requireManage("t-1", "u-2");

        mvc.perform(request.header("X-Tenant-Id", "t-1").header("X-User-Id", "u-2"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.OUTBOUND_ACCESS_DENIED.name()));

        verifyNoInteractions(campaignService);
    }

    @Test
    void readsDoNotRequireBulkMessage() throws Exception {
        mvc.perform(get("/api/v1/outbound/campaigns/camp-1").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());

        verifyNoInteractions(accessService);
    }
}
