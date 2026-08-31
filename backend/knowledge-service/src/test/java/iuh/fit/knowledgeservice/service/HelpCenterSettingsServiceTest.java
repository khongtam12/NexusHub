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

// knowledge-helpcenter-admin-plan-v0.1.md §4 P1 -- unit test thuan (mock
// repository, KHONG can Postgres).
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P8 -- 2 ca cu ve
// primaryColor/logoUrl khong con hop le (D18 da cat 2 field khoi API); thay
// bang ca kiem tra cot DB primary_color VAN duoc dien mac dinh khi tao row
// (D19 -- cot con NOT NULL, bo quen se lam vo insert).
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

    // D19 -- primary_color van la cot NOT NULL trong DB du da bien mat khoi
    // API. Row moi tao PHAI co gia tri, neu khong insert se no o Postgres.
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
        // Cot DB khong bi hang tay xoa khi API khong con dong toi no.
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
}
