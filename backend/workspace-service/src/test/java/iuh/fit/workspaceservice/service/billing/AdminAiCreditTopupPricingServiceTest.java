package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.request.UpdateAiCreditTopupPricingRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupPricingResponse;
import iuh.fit.workspaceservice.model.billing.AiCreditTopupPricing;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPricingRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminAiCreditTopupPricingServiceTest {

    @Mock
    private AiCreditTopupPricingRepository pricingRepository;
    @Mock
    private AdminAuditRecorder auditRecorder;

    private AdminAiCreditTopupPricingService service;

    @BeforeEach
    void setUp() {
        service = new AdminAiCreditTopupPricingService(pricingRepository, auditRecorder);
    }

    @Test
    void updatePricing_superAdminValidRequest_savesAndAudits() {
        AiCreditTopupPricing existing = AiCreditTopupPricing.builder()
                .id(AiCreditTopupPricing.DEFAULT_ID)
                .unitPricePer1kVnd(50_000L)
                .minCredits(1_000L)
                .maxCredits(500_000L)
                .stepCredits(1_000L)
                .currency("VND")
                .updatedAt(LocalDateTime.now(ZoneOffset.UTC))
                .build();
        when(pricingRepository.findById(AiCreditTopupPricing.DEFAULT_ID)).thenReturn(Optional.of(existing));
        when(pricingRepository.save(any(AiCreditTopupPricing.class))).thenAnswer(inv -> inv.getArgument(0));

        AdminActor superAdmin = new AdminActor("admin-1", "admin@local", AdminSystemRole.SUPER_ADMIN);
        AiCreditTopupPricingResponse res = service.updatePricing(
                new UpdateAiCreditTopupPricingRequest(60_000L, 2_000L, 1_000_000L, 1_000L, "Adjust for USD rate"),
                superAdmin);

        assertEquals(60_000L, res.unitPricePer1kVnd());
        assertEquals(2_000L, res.minCredits());
        assertEquals(1_000_000L, res.maxCredits());
        assertEquals("admin-1", res.updatedByUserId());
        verify(auditRecorder).record(
                eq(superAdmin),
                eq(TenantAdminAction.UPDATE_SUBSCRIPTION_PLAN),
                eq("PLAN"),
                eq("AI_CREDIT_TOPUP_PRICING"),
                contains("unitPricePer1kVnd=50000"),
                contains("unitPricePer1kVnd=60000"),
                eq("Adjust for USD rate"));
    }

    @Test
    void updatePricing_supportAdmin_throws403() {
        AdminActor supportAdmin = new AdminActor("admin-2", "support@local", AdminSystemRole.SUPPORT_ADMIN);
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.updatePricing(
                        new UpdateAiCreditTopupPricingRequest(60_000L, null, null, null, "try"),
                        supportAdmin));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verifyNoInteractions(pricingRepository);
    }

    @Test
    void updatePricing_blankReasonOrInvalidBounds_throws400() {
        AdminActor superAdmin = new AdminActor("admin-1", "admin@local", AdminSystemRole.SUPER_ADMIN);
        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class, () ->
                service.updatePricing(new UpdateAiCreditTopupPricingRequest(60_000L, null, null, null, " "), superAdmin));
        assertEquals(HttpStatus.BAD_REQUEST, ex1.getStatusCode());

        when(pricingRepository.findById(AiCreditTopupPricing.DEFAULT_ID)).thenReturn(Optional.empty());
        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class, () ->
                service.updatePricing(new UpdateAiCreditTopupPricingRequest(500L, null, null, null, "too cheap"), superAdmin));
        assertEquals(HttpStatus.BAD_REQUEST, ex2.getStatusCode());
    }
}

