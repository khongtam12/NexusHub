package iuh.fit.conversationservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = InternalTicketStatusController.class, properties = "FIN_TICKET_READ_SECRET=test-key")
class InternalTicketStatusControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate jdbc;

    private MockHttpServletRequestBuilder request() {
        return get("/internal/fin/current-ticket").param("tenant", "t").param("conversation", "c").param("contact", "u");
    }

    @Test void missingOrWrongKeyNeverQueriesDatabase() throws Exception {
        mvc.perform(request()).andExpect(status().isForbidden());
        mvc.perform(request().header("X-Fin-Read-Key", "wrong")).andExpect(status().isForbidden());
        verifyNoInteractions(jdbc);
    }

    @Test void bindsKeyAndScopeAndPreservesNoTicketStatus() throws Exception {
        doReturn(ResponseEntity.noContent().build()).when(jdbc)
                .query(anyString(), any(ResultSetExtractor.class), eq("t"), eq("c"), eq("u"));
        mvc.perform(request().header("X-Fin-Read-Key", "test-key")).andExpect(status().isNoContent());
    }
}
