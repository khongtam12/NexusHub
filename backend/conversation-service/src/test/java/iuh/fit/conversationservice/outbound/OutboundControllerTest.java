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
import iuh.fit.conversationservice.outbound.service.OutboundCampaignService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

        mvc.perform(post("/api/v1/outbound/campaigns/camp-1/schedule").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(ErrorCode.CAMPAIGN_NOT_EDITABLE.getCode()));
    }

    @Test
    void publicUnsubscribeNeedsNoTenantHeader() throws Exception {
        when(unsubscribeService.info("tok"))
                .thenReturn(UnsubscribeInfoResponse.builder().maskedEmail("an***@mail.test").build());

        mvc.perform(get("/api/v1/public/outbound/unsubscribe/tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedEmail").value("an***@mail.test"));
    }
}
