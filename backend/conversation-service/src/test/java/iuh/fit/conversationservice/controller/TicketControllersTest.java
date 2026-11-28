package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.dto.response.TicketTypeResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import iuh.fit.conversationservice.service.TicketService;
import iuh.fit.conversationservice.service.TicketTypeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({TicketTypeController.class, ConversationTicketController.class, TicketController.class})
class TicketControllersTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private TicketTypeService typeService;
    @MockitoBean
    private iuh.fit.conversationservice.service.FinTicketDefaultService finDefaultService;
    @MockitoBean
    private TicketService ticketService;
    @MockitoBean
    private iuh.fit.conversationservice.service.TicketSummaryService ticketSummaryService;
    @MockitoBean
    private iuh.fit.conversationservice.service.SlaSummaryService slaSummaryService;
    @MockitoBean
    private iuh.fit.conversationservice.service.ConversationService conversationService;
    @MockitoBean
    private iuh.fit.conversationservice.service.InboxAccessService inboxAccessService;

    private final iuh.fit.conversationservice.service.InboxAccessService.Requester requester =
            new iuh.fit.conversationservice.service.InboxAccessService.Requester("m-1", false);

    @Test
    void ticketViewListsConversationsWithFiltersFromHeaderTenant() throws Exception {
        org.springframework.data.domain.Page<String> ids = new org.springframework.data.domain.PageImpl<>(List.of("c-2", "c-1"));
        iuh.fit.conversationservice.dto.response.ConversationPageResponse page =
                iuh.fit.conversationservice.dto.response.ConversationPageResponse.builder().conversations(new java.util.ArrayList<>()).build();
        when(inboxAccessService.resolve("t-1", "u-1")).thenReturn(requester);
        when(ticketSummaryService.ticketConversationIds("t-1", requester, "WAITING_ON_CUSTOMER", "tt-1", TicketPriority.URGENT, 1, 15)).thenReturn(ids);
        when(conversationService.buildConversationPage(ids)).thenReturn(page);
        when(slaSummaryService.attach(page)).thenReturn(page);
        when(ticketSummaryService.attach(page)).thenReturn(page);

        mvc.perform(get("/api/v1/tickets").header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .param("status", "WAITING_ON_CUSTOMER").param("typeId", "tt-1")
                        .param("priority", "URGENT").param("page", "1"))
                .andExpect(status().isOk());

        verify(ticketSummaryService).attach(page);
    }

    @Test
    void listTypesUsesHeaderTenantAndActiveFilter() throws Exception {
        when(typeService.list("t-1", true)).thenReturn(List.of(TicketTypeResponse.builder().id("tt-1").name("Hoàn tiền").build()));

        mvc.perform(get("/api/v1/ticket-types").param("activeOnly", "true").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Hoàn tiền"));
    }

    @Test
    void createTypeParsesFields() throws Exception {
        when(typeService.create(eq("t-1"), eq("u-1"), argThat(rq -> rq.getFields().size() == 1
                && rq.getFields().get(0).getOptions().size() == 2)))
                .thenReturn(TicketTypeResponse.builder().id("tt-1").name("Hoàn tiền").build());

        mvc.perform(post("/api/v1/ticket-types")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Hoàn tiền","icon":"💸","fields":[
                                  {"label":"Lý do","type":"SELECT","required":true,"options":["Hàng lỗi","Giao sai"]}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.id").value("tt-1"));
    }

    @Test
    void deleteTypeInUseReturnsConflict() throws Exception {
        doThrow(new AppException(ErrorCode.TICKET_TYPE_IN_USE)).when(typeService).delete("t-1", "tt-1");

        mvc.perform(delete("/api/v1/ticket-types/tt-1").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isConflict());
    }

    @Test
    void conversationWithoutTicketReturnsNullData() throws Exception {
        mvc.perform(get("/api/v1/conversations/c-1/ticket").header("X-Tenant-Id", "t-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());
        verify(ticketService).getByConversation("t-1", "c-1");
    }

    @Test
    void createTicketFromConversation() throws Exception {
        when(ticketService.create(eq("t-1"), eq("u-1"), eq("c-1"), argThat(rq -> "tt-1".equals(rq.getTypeId())
                && rq.getPriority() == TicketPriority.HIGH && rq.getFieldValues().get("f_amount") instanceof Number)))
                .thenReturn(TicketResponse.builder().id("k-1").number(1024).status(TicketStatus.SUBMITTED).build());

        mvc.perform(post("/api/v1/conversations/c-1/ticket")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"typeId":"tt-1","title":"Hoàn tiền","priority":"HIGH","fieldValues":{"f_amount":150000}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.number").value(1024));
    }

    @Test
    void updateAndChangeType() throws Exception {
        when(ticketService.update(eq("t-1"), eq("u-1"), eq("k-1"), argThat(rq -> rq.getStatus() == TicketStatus.WAITING_ON_CUSTOMER
                && rq.getTitle() == null)))
                .thenReturn(TicketResponse.builder().id("k-1").status(TicketStatus.WAITING_ON_CUSTOMER).build());
        when(ticketService.changeType(eq("t-1"), eq("u-1"), eq("k-1"), argThat(rq -> "tt-2".equals(rq.getTypeId()))))
                .thenReturn(TicketResponse.builder().id("k-1").typeId("tt-2").build());

        mvc.perform(patch("/api/v1/tickets/k-1")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"WAITING_ON_CUSTOMER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WAITING_ON_CUSTOMER"));
        mvc.perform(put("/api/v1/tickets/k-1/type")
                        .header("X-Tenant-Id", "t-1").header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"typeId\":\"tt-2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeId").value("tt-2"));
    }

    @Test
    void missingTenantHeaderIsRejected() throws Exception {
        mvc.perform(get("/api/v1/ticket-types")).andExpect(status().is4xxClientError());
        verifyNoInteractions(typeService);
    }
}
