package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateHelpCenterSettingsRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.model.HelpCenterSettings;
import iuh.fit.knowledgeservice.repository.HelpCenterSettingsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HelpCenterSettingsServiceTest {

    @Mock
    private HelpCenterSettingsRepository settingsRepository;

    private HelpCenterSettingsService service;

    private HelpCenterSettingsService service() {
        return new HelpCenterSettingsService(settingsRepository);
    }

    @Test
    void adminGet_whenMissing_createsDefaultRowAndSaves() {
        service = service();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.empty());
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        HelpCenterSettingsResponse response = service.getOrCreateForAdmin("t1");

        assertEquals("Help Center", response.getSiteName());
        assertEquals("Browse articles and guides.", response.getTagline());
        verify(settingsRepository, times(1)).save(any());
    }

    @Test
    void adminGet_whenMissing_stillFillsNotNullPrimaryColorColumn() {
        service = service();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.empty());
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.getOrCreateForAdmin("t1");

        ArgumentCaptor<HelpCenterSettings> captor = ArgumentCaptor.forClass(HelpCenterSettings.class);
        verify(settingsRepository).save(captor.capture());
        assertNotNull(captor.getValue().getPrimaryColor());
    }

    @Test
    void publicGet_whenMissing_returnsDefaultsWithoutSaving() {
        service = service();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.empty());

        PublicHelpCenterSettingsResponse response = service.getForPublic("t1");

        assertEquals("Help Center", response.getSiteName());
        assertEquals("Browse articles and guides.", response.getTagline());
        verify(settingsRepository, never()).save(any());
    }

    @Test
    void update_onlySiteName_keepsOtherFieldsUnchanged() {
        service = service();
        HelpCenterSettings existing = HelpCenterSettings.builder()
                .id("s1").tenantId("t1")
                .siteName("Old name").tagline("Old tagline")
                .primaryColor("#111111")
                .build();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        UpdateHelpCenterSettingsRequest request = UpdateHelpCenterSettingsRequest.builder()
                .siteName("New name")
                .build();
        HelpCenterSettingsResponse response = service.update("t1", "user-1", request);

        assertEquals("New name", response.getSiteName());
        assertEquals("Old tagline", response.getTagline());
        assertEquals("user-1", response.getUpdatedBy());
        assertEquals("#111111", existing.getPrimaryColor());
    }

    @Test
    void update_emptyTagline_clearsIt() {
        service = service();
        HelpCenterSettings existing = HelpCenterSettings.builder()
                .id("s1").tenantId("t1")
                .siteName("Acme").tagline("Old tagline")
                .primaryColor("#111111")
                .build();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        HelpCenterSettingsResponse response = service.update("t1", "user-1",
                UpdateHelpCenterSettingsRequest.builder().tagline("").build());

        assertNull(response.getTagline());
    }

    @Test
    void update_blankSiteName_throwsBadRequest() {
        service = service();
        when(settingsRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(HelpCenterSettings.builder()
                        .tenantId("t1").siteName("x").primaryColor("#000000").build()));

        UpdateHelpCenterSettingsRequest request = UpdateHelpCenterSettingsRequest.builder()
                .siteName("   ")
                .build();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.update("t1", "user-1", request));
        assertEquals(400, ex.getStatusCode().value());
        verify(settingsRepository, never()).save(any());
    }

    @Test
    void update_logoAndColor_areSavedAndShownPublicly() {
        service = service();
        HelpCenterSettings existing = HelpCenterSettings.builder()
                .id("s1").tenantId("t1").siteName("Acme").primaryColor("#111111").build();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        HelpCenterSettingsResponse response = service.update("t1", "user-1", UpdateHelpCenterSettingsRequest.builder()
                .logoUrl(" https://cdn.example.com/logo.png ").primaryColor("#EA580C").build());

        assertEquals("https://cdn.example.com/logo.png", response.getLogoUrl());
        assertEquals("#ea580c", response.getPrimaryColor());
        PublicHelpCenterSettingsResponse publicSettings = service.getForPublic("t1");
        assertEquals("https://cdn.example.com/logo.png", publicSettings.getLogoUrl());
        assertEquals("#ea580c", publicSettings.getPrimaryColor());
    }

    @Test
    void update_emptyLogo_removesIt() {
        service = service();
        HelpCenterSettings existing = HelpCenterSettings.builder()
                .id("s1").tenantId("t1").siteName("Acme").primaryColor("#111111")
                .logoUrl("https://cdn.example.com/logo.png").build();
        when(settingsRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertNull(service.update("t1", "user-1",
                UpdateHelpCenterSettingsRequest.builder().logoUrl("").build()).getLogoUrl());
    }

    @Test
    void update_badLogoOrColor_throwsBadRequest() {
        service = service();
        when(settingsRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(HelpCenterSettings.builder()
                        .tenantId("t1").siteName("x").primaryColor("#000000").build()));

        for (String logo : new String[]{"javascript:alert(1)", "/relative/logo.png", "data:image/png;base64,AA"}) {
            assertThrows(ResponseStatusException.class, () -> service.update("t1", "u",
                    UpdateHelpCenterSettingsRequest.builder().logoUrl(logo).build()), logo);
        }
        for (String color : new String[]{"red", "#fff", "#12345g", "ea580c"}) {
            assertThrows(ResponseStatusException.class, () -> service.update("t1", "u",
                    UpdateHelpCenterSettingsRequest.builder().primaryColor(color).build()), color);
        }
        verify(settingsRepository, never()).save(any());
    }
}
