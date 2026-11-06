package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.TicketTypeRequest;
import iuh.fit.conversationservice.dto.response.TicketTypeResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TicketType;
import iuh.fit.conversationservice.repository.TicketRepository;
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * CRUD loại ticket. Thao tác ghi cần settings:general (api-gateway kiểm tra).
 * Loại đang được ticket dùng thì không xoá được, chỉ tắt.
 */
@Service
@RequiredArgsConstructor
public class TicketTypeService {

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_ICON_LENGTH = 16;
    static final int MAX_DESCRIPTION_LENGTH = 500;

    private final TicketTypeRepository typeRepository;
    private final TicketRepository ticketRepository;
    private final TicketFieldValidator fieldValidator;
    private final TicketPresenter presenter;

    @Transactional(readOnly = true)
    public List<TicketTypeResponse> list(String tenantId, boolean activeOnly) {
        return typeRepository.findAllForTenant(tenantId).stream()
                .filter(type -> !activeOnly || type.isActive())
                .map(presenter::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TicketTypeResponse get(String tenantId, String id) {
        return presenter.toResponse(find(tenantId, id));
    }

    @Transactional
    public TicketTypeResponse create(String tenantId, String userId, TicketTypeRequest request) {
        TicketType type = TicketType.builder().tenantId(tenantId).createdBy(userId).build();
        apply(tenantId, type, request, null);
        type.setUpdatedBy(userId);
        return presenter.toResponse(typeRepository.save(type));
    }

    @Transactional
    public TicketTypeResponse update(String tenantId, String userId, String id, TicketTypeRequest request) {
        TicketType type = find(tenantId, id);
        apply(tenantId, type, request, type.getId());
        type.setUpdatedBy(userId);
        return presenter.toResponse(typeRepository.save(type));
    }

    @Transactional
    public void delete(String tenantId, String id) {
        TicketType type = find(tenantId, id);
        if (ticketRepository.existsByTypeId(type.getId())) {
            throw new AppException(ErrorCode.TICKET_TYPE_IN_USE);
        }
        typeRepository.delete(type);
    }

    Optional<TicketType> findOptional(String tenantId, String id) {
        return id == null ? Optional.empty() : typeRepository.findByIdAndTenantId(id, tenantId);
    }

    TicketType find(String tenantId, String id) {
        return typeRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
    }

    private void apply(String tenantId, TicketType type, TicketTypeRequest request, String excludeId) {
        if (request == null) {
            throw new AppException(ErrorCode.TICKET_TYPE_NAME_REQUIRED);
        }
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            throw new AppException(ErrorCode.TICKET_TYPE_NAME_REQUIRED);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new AppException(ErrorCode.TICKET_TYPE_NAME_TOO_LONG);
        }
        String icon = blankToNull(request.getIcon());
        String description = blankToNull(request.getDescription());
        if ((icon != null && icon.length() > MAX_ICON_LENGTH)
                || (description != null && description.length() > MAX_DESCRIPTION_LENGTH)) {
            throw new AppException(ErrorCode.TICKET_TYPE_INVALID);
        }
        if (typeRepository.existsDuplicateName(tenantId, name, excludeId)) {
            throw new AppException(ErrorCode.TICKET_TYPE_NAME_DUPLICATED);
        }

        type.setName(name);
        type.setIcon(icon);
        type.setDescription(description);
        if (request.getActive() != null) {
            type.setActive(request.getActive());
        }
        type.setFields(fieldValidator.normalizeDefinitions(request.getFields(), type.getFields()));
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
