package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.TicketTypeRequest;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.FinTicketDefault;
import iuh.fit.conversationservice.model.TicketType;
import iuh.fit.conversationservice.repository.FinTicketDefaultRepository;
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FinTicketDefaultService {

    public static final String DEFAULT_FIN_TYPE_NAME = "Yêu cầu hỗ trợ chung";

    private final FinTicketDefaultRepository finDefaultRepository;
    private final TicketTypeRepository typeRepository;
    private final TicketTypeService typeService;

    public record FinDefaultResponse(String typeId, String typeName, boolean eligible, String warning) {}

    @Transactional(readOnly = true)
    public FinDefaultResponse getDefault(String tenantId) {
        return finDefaultRepository.findById(tenantId)
                .map(def -> toResponse(tenantId, def.getTypeId()))
                .orElseGet(() -> new FinDefaultResponse(null, null, false, null));
    }

    @Transactional
    public FinDefaultResponse setDefault(String tenantId, String userId, String typeId, boolean createDefault) {
        if (createDefault) {
            return createAndSelectDefault(tenantId, userId);
        }
        if (typeId == null || typeId.isBlank()) {
            finDefaultRepository.findById(tenantId).ifPresent(finDefaultRepository::delete);
            return new FinDefaultResponse(null, null, false, null);
        }
        TicketType type = typeRepository.findByIdAndTenantId(typeId.trim(), tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
        if (!type.isActive()) {
            throw new AppException(ErrorCode.TICKET_TYPE_INACTIVE);
        }
        if (hasRequiredField(type)) {
            throw new AppException(ErrorCode.FIN_DEFAULT_TICKET_TYPE_HAS_REQUIRED_FIELDS);
        }
        finDefaultRepository.save(FinTicketDefault.builder()
                .tenantId(tenantId)
                .typeId(type.getId())
                .build());
        return new FinDefaultResponse(type.getId(), type.getName(), true, null);
    }

    @Transactional
    public void clearIfMatches(String tenantId, String typeId) {
        if (typeId == null || typeId.isBlank()) {
            return;
        }
        finDefaultRepository.findById(tenantId)
                .filter(def -> typeId.equals(def.getTypeId()))
                .ifPresent(finDefaultRepository::delete);
    }

    private FinDefaultResponse createAndSelectDefault(String tenantId, String userId) {
        TicketType type = typeRepository.findAllForTenant(tenantId).stream()
                .filter(t -> DEFAULT_FIN_TYPE_NAME.equalsIgnoreCase(t.getName()) && t.isActive() && !hasRequiredField(t))
                .findFirst()
                .orElseGet(() -> {
                    TicketTypeRequest req = new TicketTypeRequest();
                    req.setName(DEFAULT_FIN_TYPE_NAME);
                    req.setIcon("🎫");
                    req.setDescription("Loại ticket mặc định cho yêu cầu hỗ trợ do Fin AI tạo.");
                    req.setActive(true);
                    req.setFields(List.of());
                    var created = typeService.create(tenantId, userId, req);
                    return typeRepository.findByIdAndTenantId(created.getId(), tenantId).orElseThrow();
                });
        finDefaultRepository.save(FinTicketDefault.builder()
                .tenantId(tenantId)
                .typeId(type.getId())
                .build());
        return new FinDefaultResponse(type.getId(), type.getName(), true, null);
    }

    private FinDefaultResponse toResponse(String tenantId, String typeId) {
        TicketType type = typeRepository.findByIdAndTenantId(typeId, tenantId).orElse(null);
        if (type == null) {
            return new FinDefaultResponse(typeId, null, false, "Loại ticket đã chọn không còn tồn tại.");
        }
        if (!type.isActive()) {
            return new FinDefaultResponse(type.getId(), type.getName(), false,
                    "Loại ticket này đang bị tắt — Fin AI sẽ chuyển nhân viên cho đến khi bạn bật lại hoặc chọn loại khác.");
        }
        if (hasRequiredField(type)) {
            return new FinDefaultResponse(type.getId(), type.getName(), false,
                    "Loại ticket này có trường bắt buộc — Fin AI không thể tự tạo cho đến khi bạn bỏ bắt buộc hoặc chọn loại khác.");
        }
        return new FinDefaultResponse(type.getId(), type.getName(), true, null);
    }

    private static boolean hasRequiredField(TicketType type) {
        return type.getFields() != null && type.getFields().stream().anyMatch(f -> f.isRequired());
    }
}

