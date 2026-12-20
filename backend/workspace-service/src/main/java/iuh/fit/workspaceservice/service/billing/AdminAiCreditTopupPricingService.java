package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.request.UpdateAiCreditTopupPricingRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupPricingResponse;
import iuh.fit.workspaceservice.model.billing.AiCreditTopupPricing;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPricingRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class AdminAiCreditTopupPricingService {

    private final AiCreditTopupPricingRepository pricingRepository;
    private final AdminAuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public AiCreditTopupPricingResponse getPricing() {
        AiCreditTopupPricing current = pricingRepository.findById(AiCreditTopupPricing.DEFAULT_ID)
                .orElseGet(this::defaultPricing);
        return toResponse(current);
    }

    @Transactional
    public AiCreditTopupPricingResponse updatePricing(
            UpdateAiCreditTopupPricingRequest request,
            AdminActor actor) {
        if (actor == null || !actor.isSuperAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SUPER_ADMIN role is required");
        }
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }

        AiCreditTopupPricing current = pricingRepository.findById(AiCreditTopupPricing.DEFAULT_ID)
                .orElseGet(this::defaultPricing);

        long unitPrice = request.unitPricePer1kVnd() != null
                ? request.unitPricePer1kVnd()
                : current.getUnitPricePer1kVnd();
        long minCredits = request.minCredits() != null ? request.minCredits() : current.getMinCredits();
        long maxCredits = request.maxCredits() != null ? request.maxCredits() : current.getMaxCredits();
        long stepCredits = request.stepCredits() != null ? request.stepCredits() : current.getStepCredits();

        if (unitPrice < 1_000L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unitPricePer1kVnd must be at least 1000 VND");
        }
        if (stepCredits < 100L || stepCredits % 100L != 0L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "stepCredits must be a multiple of 100");
        }
        if (minCredits < 1_000L || minCredits % stepCredits != 0L) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "minCredits must be at least 1000 and a multiple of stepCredits");
        }
        if (maxCredits < minCredits || maxCredits % stepCredits != 0L) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "maxCredits must be >= minCredits and a multiple of stepCredits");
        }

        String valueBefore = formatAudit(current);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        current.setId(AiCreditTopupPricing.DEFAULT_ID);
        current.setUnitPricePer1kVnd(unitPrice);
        current.setMinCredits(minCredits);
        current.setMaxCredits(maxCredits);
        current.setStepCredits(stepCredits);
        current.setCurrency("VND");
        current.setUpdatedByUserId(actor.userId());
        current.setUpdatedAt(now);

        AiCreditTopupPricing saved = pricingRepository.save(current);

        auditRecorder.record(
                actor,
                TenantAdminAction.UPDATE_SUBSCRIPTION_PLAN,
                "PLAN",
                "AI_CREDIT_TOPUP_PRICING",
                valueBefore,
                formatAudit(saved),
                request.reason().trim());

        return toResponse(saved);
    }

    private AiCreditTopupPricing defaultPricing() {
        return AiCreditTopupPricing.builder()
                .id(AiCreditTopupPricing.DEFAULT_ID)
                .unitPricePer1kVnd(AiCreditTopupService.UNIT_PRICE_PER_1K_VND)
                .minCredits(AiCreditTopupService.MIN_CREDITS)
                .maxCredits(AiCreditTopupService.MAX_CREDITS)
                .stepCredits(AiCreditTopupService.STEP_CREDITS)
                .currency("VND")
                .updatedByUserId("system")
                .updatedAt(LocalDateTime.now(ZoneOffset.UTC))
                .build();
    }

    private String formatAudit(AiCreditTopupPricing p) {
        return "unitPricePer1kVnd=" + p.getUnitPricePer1kVnd()
                + ",minCredits=" + p.getMinCredits()
                + ",maxCredits=" + p.getMaxCredits()
                + ",stepCredits=" + p.getStepCredits();
    }

    private AiCreditTopupPricingResponse toResponse(AiCreditTopupPricing p) {
        return new AiCreditTopupPricingResponse(
                p.getUnitPricePer1kVnd(),
                p.getMinCredits(),
                p.getMaxCredits(),
                p.getStepCredits(),
                p.getCurrency(),
                p.getUpdatedByUserId(),
                p.getUpdatedAt()
        );
    }
}

