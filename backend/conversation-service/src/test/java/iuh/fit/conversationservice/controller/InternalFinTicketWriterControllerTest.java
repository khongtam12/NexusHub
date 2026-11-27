package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.service.FinTicketWriter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(value=InternalFinTicketWriterController.class,properties="FIN_TICKET_WRITE_SECRET=test-write")
class InternalFinTicketWriterControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean FinTicketWriter writer;

    @Test void readCredentialCannotWrite() throws Exception {
        mvc.perform(post("/internal/fin/tickets").contentType("application/json").content("{}")
                .header("X-Fin-Read-Key","test-write")).andExpect(status().isForbidden());
        verifyNoInteractions(writer);
    }

    @Test void writerReturnsOnlyReceipt() throws Exception {
        var id = java.util.UUID.randomUUID();
        when(writer.create("t","c","u",id,"A")).thenReturn(new FinTicketWriter.Receipt(12,"SUBMITTED",true));
        mvc.perform(post("/internal/fin/tickets").contentType("application/json")
                .header("X-Fin-Write-Key","test-write")
                .content("{\"tenant\":\"t\",\"conversation\":\"c\",\"contact\":\"u\",\"actionId\":\""+id+"\",\"title\":\"A\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ticketNumber").value(12))
                .andExpect(jsonPath("$.created").value(true)).andExpect(jsonPath("$.assigneeId").doesNotExist());
    }

    @Test void readyReturnsNoContentWhenAbsentAndOkWhenTicketExists() throws Exception {
        when(writer.ready("t","c1","u")).thenReturn(java.util.Optional.empty());
        mvc.perform(post("/internal/fin/tickets/ready").contentType("application/json")
                .header("X-Fin-Write-Key","test-write")
                .content("{\"tenant\":\"t\",\"conversation\":\"c1\",\"contact\":\"u\"}"))
                .andExpect(status().isNoContent());

        when(writer.ready("t","c2","u")).thenReturn(java.util.Optional.of(new FinTicketWriter.Receipt(12,"IN_PROGRESS",false)));
        mvc.perform(post("/internal/fin/tickets/ready").contentType("application/json")
                .header("X-Fin-Write-Key","test-write")
                .content("{\"tenant\":\"t\",\"conversation\":\"c2\",\"contact\":\"u\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketNumber").value(12))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.created").value(false));
    }
}
