package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.service.ConversationService;
import iuh.fit.conversationservice.service.access.ConversationVisibility;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ConversationHandoffControllerTest {

    @Test
    void staffReturnToFinUsesTheScopedStatusPath() throws Exception {
        var service = mock(ConversationService.class);
        var visibility = mock(ConversationVisibility.class);
        var mvc = MockMvcBuilders.standaloneSetup(
                new ConversationController(service, null, null, null, null, null, visibility)).build();
        when(service.updateStatusAsAgent(eq("t-1"), eq("c-1"), any()))
                .thenReturn(new ConversationDetailResponse());

        mvc.perform(patch("/api/v1/conversations/c-1/status")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toStatus\":\"BOT_HANDLED\",\"trigger\":\"AGENT_RETURN_TO_BOT\"}"))
                .andExpect(status().isOk());

        verify(visibility).requireReplyMember("t-1", "u-1", "c-1");
        verify(service).updateStatusAsAgent(eq("t-1"), eq("c-1"), any());
        verify(service, never()).updateStatus(any(), any());
    }

    @Test
    void internalHandoffBindsTenantAndReturnsWhetherOwnershipChanged() throws Exception {
        var service = mock(ConversationService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new InternalAiHandoffController(service)).build();
        when(service.recordAiHandoff("t-1", "c-1", "unanswerable")).thenReturn(true, false);

        var request = post("/internal/fin/conversations/c-1/handoff")
                .header("X-Tenant-Id", "t-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"unanswerable\"}");
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(true));
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.accepted").value(false));
        mvc.perform(post("/internal/fin/conversations/c-1/handoff").contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isBadRequest());
        verify(service, times(2)).recordAiHandoff("t-1", "c-1", "unanswerable");
        verifyNoMoreInteractions(service);
    }
}
