package iuh.fit.knowledgeservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.response.HelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.service.HelpCenterSettingsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// knowledge-helpcenter-admin-plan-v0.1.md §4 P2 -- slice test (MockMvc,
// service mock) khong can DB/gateway that.
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P8 -- da bo logoUrl/
// primaryColor (D18). Ca "client cu gui thua field da bo" duoc giu lai lam
// test hoi quy: Spring Boot mac dinh tat FAIL_ON_UNKNOWN_PROPERTIES nen
// request kieu do PHAI van 200, khong duoc thanh 400.
@WebMvcTest(HelpCenterSettingsController.class)
class HelpCenterSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private HelpCenterSettingsService settingsService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void getSettings_returns200WithFullPayload() throws Exception {
        when(settingsService.getOrCreateForAdmin("tenant-1")).thenReturn(HelpCenterSettingsResponse.builder()
                .siteName("Help Center")
                .tagline("Browse articles and guides.")
                .updatedAt(LocalDateTime.now())
                .updatedBy(null)
                .build());

        mockMvc.perform(get("/api/v1/knowledge/helpcenter/settings").header("X-Tenant-Id", "tenant-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("Help Center"))
                .andExpect(jsonPath("$.tagline").value("Browse articles and guides."))
                .andExpect(jsonPath("$.primaryColor").doesNotExist())
                .andExpect(jsonPath("$.logoUrl").doesNotExist());
    }

    @Test
    void updateSettings_valid_returns200() throws Exception {
        when(settingsService.update(anyString(), anyString(), any())).thenReturn(HelpCenterSettingsResponse.builder()
                .siteName("Acme Support")
                .tagline("We're here to help")
                .updatedAt(LocalDateTime.now())
                .updatedBy("user-1")
                .build());

        mockMvc.perform(put("/api/v1/knowledge/helpcenter/settings")
                        .header("X-Tenant-Id", "tenant-1")
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "siteName", "Acme Support",
                                "tagline", "We're here to help"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("Acme Support"));
    }

    @Test
    void updateSettings_withRemovedFields_ignoresThemAndReturns200() throws Exception {
        when(settingsService.update(anyString(), anyString(), any())).thenReturn(HelpCenterSettingsResponse.builder()
                .siteName("Acme Support")
                .updatedAt(LocalDateTime.now())
                .updatedBy("user-1")
                .build());

        mockMvc.perform(put("/api/v1/knowledge/helpcenter/settings")
                        .header("X-Tenant-Id", "tenant-1")
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "siteName", "Acme Support",
                                "primaryColor", "#ff6600",
                                "logoUrl", "https://example.com/logo.png"))))
                .andExpect(status().isOk());
    }

    @Test
    void updateSettings_blankSiteName_returns400() throws Exception {
        when(settingsService.update(anyString(), anyString(), any()))
                .thenThrow(new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "siteName must be 1-80 characters"));

        mockMvc.perform(put("/api/v1/knowledge/helpcenter/settings")
                        .header("X-Tenant-Id", "tenant-1")
                        .header("X-User-Id", "user-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("siteName", "   "))))
                .andExpect(status().isBadRequest());
    }
}
