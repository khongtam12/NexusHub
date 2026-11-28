package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.dto.response.InboxSidebarSummaryResponse;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.InboxChannelView;
import iuh.fit.conversationservice.outbound.service.CampaignNameResolver;
import iuh.fit.conversationservice.service.*;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.model.Conversation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConversationController.class)
class ConversationControllerSlaTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private ConversationService conversationService;
    @MockitoBean
    private EmailReplyService emailReplyService;
    @MockitoBean
    private AgentStatusService agentStatusService;
    @MockitoBean
    private SlaSummaryService slaSummaryService;
    @MockitoBean
    private iuh.fit.conversationservice.service.TicketSummaryService ticketSummaryService;
    @MockitoBean
    private CampaignNameResolver campaignNameResolver;
    @MockitoBean
    private iuh.fit.conversationservice.service.InboxAccessService inboxAccessService;

    @Test
    void slaWarningListUsesOrderedIdsAndAttachesSla() throws Exception {
        Page<String> ids = new PageImpl<>(List.of("c2", "c1"));
        ConversationPageResponse page = ConversationPageResponse.builder().conversations(new ArrayList<>()).build();
        when(slaSummaryService.warningConversationIds("t-1", 0, 15)).thenReturn(ids);
        when(conversationService.buildConversationPage(ids)).thenReturn(page);
        when(slaSummaryService.attach(page)).thenReturn(page);

        mvc.perform(get("/api/v1/conversations/tenant/t-1/sla-warning").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());

        verify(slaSummaryService).attach(page);
        verify(ticketSummaryService).attach(page);
    }

    @Test
    void slaWarningRejectsOtherTenantInPath() throws Exception {
        mvc.perform(get("/api/v1/conversations/tenant/t-2/sla-warning").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.TENANT_ACCESS_DENIED.name()));

        verifyNoInteractions(slaSummaryService);
    }

    @Test
    void sidebarCountsSlaWarningByHeaderTenant() throws Exception {
        when(conversationService.getSidebarSummary("m-1", "spoofed")).thenReturn(new InboxSidebarSummaryResponse());
        when(slaSummaryService.countWarning("t-1")).thenReturn(4);

        mvc.perform(get("/api/v1/conversations/sidebar-summary/members/m-1")
                        .param("tenantId", "spoofed").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.slaWarning").value(4));

        verify(slaSummaryService).countWarning(eq("t-1"));
    }

    @Test
    void sidebarCountsChannelViewsByHeaderTenant() throws Exception {
        when(conversationService.getSidebarSummary("m-1", "spoofed")).thenReturn(new InboxSidebarSummaryResponse());
        when(conversationService.countAssignedByChannelView("t-1", "m-1", InboxChannelView.SOCIAL)).thenReturn(3);

        mvc.perform(get("/api/v1/conversations/sidebar-summary/members/m-1")
                        .param("tenantId", "spoofed").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.whatsapp").value(3))
                .andExpect(jsonPath("$.counts.email").value(0))
                .andExpect(jsonPath("$.counts.messenger").value(0));
    }

    @Test
    void channelViewListUsesHeaderTenant() throws Exception {
        ConversationPageResponse page = ConversationPageResponse.builder().conversations(new ArrayList<>()).build();
        when(conversationService.getAssignedConversationsByChannelView("t-1", "a-1", InboxChannelView.EMAIL, 0, 15))
                .thenReturn(page);
        when(slaSummaryService.attach(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(get("/api/v1/conversations/channel-view/email")
                        .param("agentId", "a-1").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());

        verify(conversationService).getAssignedConversationsByChannelView("t-1", "a-1", InboxChannelView.EMAIL, 0, 15);
        verify(ticketSummaryService).attach(page);
    }

    @Test
    void serviceQueueViewsUseHeaderTenant() throws Exception {
        ConversationPageResponse page = ConversationPageResponse.builder().conversations(new ArrayList<>()).build();
        when(conversationService.getNeedsTeammateInputConversations("t-1", 0, 15)).thenReturn(page);
        when(conversationService.getEscalatedConversations("t-1", 1, 15)).thenReturn(page);
        when(slaSummaryService.attach(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(get("/api/v1/conversations/needs-input").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/conversations/escalated").param("page", "1").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());

        verify(conversationService).getNeedsTeammateInputConversations("t-1", 0, 15);
        verify(conversationService).getEscalatedConversations("t-1", 1, 15);
    }

    @Test
    void sidebarCountsEscalatedByHeaderTenant() throws Exception {
        when(conversationService.getSidebarSummary("m-1", "spoofed")).thenReturn(new InboxSidebarSummaryResponse());
        when(conversationService.countEscalated("t-1")).thenReturn(5);

        mvc.perform(get("/api/v1/conversations/sidebar-summary/members/m-1")
                        .param("tenantId", "spoofed").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.escalated").value(5));
    }

    @Test
    void channelViewRejectsUnknownView() throws Exception {
        mvc.perform(get("/api/v1/conversations/channel-view/phone")
                        .param("agentId", "a-1").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INBOX_VIEW_INVALID.name()));
    }

    @Test
    void activeListAttachesSla() throws Exception {
        ConversationPageResponse page = ConversationPageResponse.builder().conversations(new ArrayList<>()).build();
        when(conversationService.getAllConvesationActive("t-1", 0, 15)).thenReturn(page);
        when(slaSummaryService.attach(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(get("/api/v1/conversations/tenant/t-1/active").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk());

        verify(slaSummaryService).attach(page);
    }
    @Test
    void statusUpdateRetriesOnConcurrentModification() throws Exception {
        when(conversationService.updateStatus(eq("c-1"), any(UpdateConversationStatusRequest.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Conversation.class, "c-1"))
                .thenReturn(new ConversationDetailResponse());

        mvc.perform(patch("/api/v1/conversations/c-1/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toStatus\":\"RESOLVED\",\"trigger\":\"AGENT_RESOLVE\"}"))
                .andExpect(status().isOk());

        verify(conversationService, times(2)).updateStatus(eq("c-1"), any(UpdateConversationStatusRequest.class));
    }

    @Test
    void statusUpdateGivesUpAfterThreeConflicts() throws Exception {
        when(conversationService.updateStatus(eq("c-1"), any(UpdateConversationStatusRequest.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Conversation.class, "c-1"));

        mvc.perform(patch("/api/v1/conversations/c-1/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toStatus\":\"RESOLVED\",\"trigger\":\"AGENT_RESOLVE\"}"))
                .andExpect(jsonPath("$.code").value(ErrorCode.CONVERSATION_STATE_OUTDATED.name()));

        verify(conversationService, times(3)).updateStatus(eq("c-1"), any(UpdateConversationStatusRequest.class));
    }
}
