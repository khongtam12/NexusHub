package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
import iuh.fit.conversationservice.dto.response.SlaPolicyResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.SlaMetric;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.service.SlaClockService;
import iuh.fit.conversationservice.service.SlaPolicyService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({SlaPolicyController.class, ConversationSlaController.class})
class SlaControllersTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private SlaPolicyService policyService;
    @MockitoBean
    private SlaClockService slaClockService;

    @Test
    void createPolicyUsesHeaderIdentity() throws Exception {
        when(policyService.create(eq("t-1"), eq("u-1"), any()))
                .thenReturn(SlaPolicyResponse.builder().id("p-1").name("VIP").firstResponseMinutes(60).build());

        mvc.perform(post("/api/v1/sla-policies")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"VIP","firstResponseMinutes":60,"businessHoursOnly":true,"inboxIds":["inbox-a"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.id").value("p-1"));

        verify(policyService).create(eq("t-1"), eq("u-1"), argThat(req ->
                "VIP".equals(req.getName()) && req.getFirstResponseMinutes() == 60
                        && Boolean.TRUE.equals(req.getBusinessHoursOnly()) && req.getInboxIds().equals(List.of("inbox-a"))));
    }

    @Test
    void missingPolicyMapsTo404() throws Exception {
        when(policyService.get("t-1", "nope")).thenThrow(new AppException(ErrorCode.SLA_POLICY_NOT_FOUND));

        mvc.perform(get("/api/v1/sla-policies/nope").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(ErrorCode.SLA_POLICY_NOT_FOUND.getCode()));
    }

    @Test
    void conversationSlaSerializesInstantsAsIso() throws Exception {
        Instant due = Instant.parse("2026-11-02T04:00:00Z");
        when(slaClockService.get("t-1", "conv-1")).thenReturn(ConversationSlaResponse.builder()
                .conversationId("conv-1").policyName("VIP").attachedAt(Instant.parse("2026-11-02T03:00:00Z"))
                .targets(List.of(ConversationSlaResponse.Target.builder()
                        .metric(SlaMetric.FIRST_RESPONSE).status(SlaTargetStatus.ACTIVE).targetMinutes(60)
                        .startedAt(Instant.parse("2026-11-02T03:00:00Z")).warnAt(Instant.parse("2026-11-02T03:48:00Z"))
                        .dueAt(due).build()))
                .build());

        mvc.perform(get("/api/v1/conversations/conv-1/sla").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targets[0].metric").value("FIRST_RESPONSE"))
                .andExpect(jsonPath("$.data.targets[0].dueAt").value("2026-11-02T04:00:00Z"));
    }

    @Test
    void removeSlaPassesUser() throws Exception {
        when(slaClockService.remove("t-1", "conv-1", "u-1"))
                .thenReturn(ConversationSlaResponse.builder().conversationId("conv-1").removed(true).targets(List.of()).build());

        mvc.perform(delete("/api/v1/conversations/conv-1/sla").header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true));
    }
}
