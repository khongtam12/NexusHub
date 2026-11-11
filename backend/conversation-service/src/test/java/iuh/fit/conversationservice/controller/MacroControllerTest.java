package iuh.fit.conversationservice.controller;

import iuh.fit.conversationservice.dto.response.MacroResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.MacroVisibility;
import iuh.fit.conversationservice.service.MacroService;
import iuh.fit.conversationservice.service.MacroVariableService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MacroController.class)
@Import(MacroVariableService.class)
class MacroControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MacroService macroService;

    @Test
    void listPassesHeadersAndScopeParams() throws Exception {
        when(macroService.list(any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(List.of(MacroResponse.builder().id("m-1").name("Hi").build()));

        mvc.perform(get("/api/v1/macros")
                        .header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1")
                        .param("scoped", "true")
                        .param("inboxId", "inbox-a")
                        .param("visibility", "SHARED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("m-1"));

        verify(macroService).list("t-1", "u-1", true, "inbox-a", MacroVisibility.SHARED, null);
    }

    @Test
    void variablesRouteIsNotTreatedAsMacroId() throws Exception {
        mvc.perform(get("/api/v1/macros/variables")
                        .header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].key").value("customer_name"));

        verifyNoInteractions(macroService);
    }

    @Test
    void createSharedUsesHeaderIdentityNotBody() throws Exception {
        when(macroService.createShared(eq("t-1"), eq("u-1"), any()))
                .thenReturn(MacroResponse.builder().id("m-1").name("Refund").build());

        mvc.perform(post("/api/v1/macros/shared")
                        .header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Refund","body":"Chào {{customer_name}}","tenantId":"spoofed",
                                 "actions":[{"type":"ADD_TAG","params":{"tagId":"t1"}}],"inboxIds":["inbox-a"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.id").value("m-1"));

        verify(macroService).createShared(eq("t-1"), eq("u-1"), argThat(req ->
                "Refund".equals(req.getName())
                        && req.getActions().size() == 1
                        && req.getInboxIds().equals(List.of("inbox-a"))));
    }

    @Test
    void missingTenantHeaderIsRejected() throws Exception {
        mvc.perform(get("/api/v1/macros").header("X-User-Id", "u-1"))
                .andExpect(status().is4xxClientError());

        verifyNoInteractions(macroService);
    }

    @Test
    void notFoundMapsToHttp404WithErrorCode() throws Exception {
        doThrow(new AppException(ErrorCode.MACRO_NOT_FOUND))
                .when(macroService).deletePersonal("t-1", "u-1", "m-x");

        mvc.perform(delete("/api/v1/macros/personal/m-x")
                        .header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(ErrorCode.MACRO_NOT_FOUND.getCode()));
    }

    @Test
    void recordUsageRoute() throws Exception {
        mvc.perform(post("/api/v1/macros/m-1/usage")
                        .header("X-Tenant-Id", "t-1")
                        .header("X-User-Id", "u-1"))
                .andExpect(status().isOk());

        verify(macroService).recordUsage("t-1", "u-1", "m-1");
    }
}
