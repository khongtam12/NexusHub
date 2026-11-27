package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.MacroActionDto;
import iuh.fit.conversationservice.dto.request.MacroRequest;
import iuh.fit.conversationservice.dto.response.MacroResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.MacroMapper;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.Macro;
import iuh.fit.conversationservice.model.MacroActionType;
import iuh.fit.conversationservice.model.MacroVisibility;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.MacroRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * CRUD macro. Permission theo từng thao tác (create/edit/delete shared, personal) đã được
 * api-gateway kiểm tra theo path; service chỉ kiểm tra tenant, quyền sở hữu và dữ liệu.
 */
@Service
@RequiredArgsConstructor
public class MacroService {

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_BODY_LENGTH = 5000;
    static final int MAX_ACTIONS = 10;
    static final int MAX_INBOXES = 50;

    private static final Set<MacroActionType> SINGLE_USE_ACTIONS = EnumSet.of(
            MacroActionType.ASSIGN_TEAMMATE,
            MacroActionType.ASSIGN_TEAM_INBOX,
            MacroActionType.SET_STATUS);

    private final MacroRepository macroRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final MacroVariableService variableService;
    private final MacroMapper mapper;

    /**
     * Danh sách macro người dùng được thấy: mọi macro shared của tenant và macro personal của chính họ.
     *
     * @param scoped  true khi gọi từ composer: chỉ giữ macro shared dùng được ở {@code inboxId}
     *                (macro không giới hạn inbox, hoặc có chứa inboxId). inboxId null nghĩa là
     *                conversation chưa thuộc inbox nào, khi đó chỉ còn macro không giới hạn.
     */
    @Transactional(readOnly = true)
    public List<MacroResponse> list(String tenantId, String userId, boolean scoped, String inboxId,
                                    MacroVisibility visibility, String search) {
        String keyword = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String normalizedInboxId = blankToNull(inboxId);

        return macroRepository.findAccessible(tenantId, userId).stream()
                .filter(macro -> visibility == null || macro.getVisibility() == visibility)
                .filter(macro -> !scoped || isUsableInInbox(macro, normalizedInboxId))
                .filter(macro -> keyword.isEmpty() || macro.getName().toLowerCase(Locale.ROOT).contains(keyword))
                .map(mapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public MacroResponse get(String tenantId, String userId, String id) {
        return mapper.toResponse(findAccessible(tenantId, userId, id));
    }

    @Transactional
    public MacroResponse createShared(String tenantId, String userId, MacroRequest request) {
        return create(tenantId, userId, MacroVisibility.SHARED, request);
    }

    @Transactional
    public MacroResponse createPersonal(String tenantId, String userId, MacroRequest request) {
        return create(tenantId, userId, MacroVisibility.PERSONAL, request);
    }

    @Transactional
    public MacroResponse updateShared(String tenantId, String userId, String id, MacroRequest request) {
        Macro macro = findOwned(tenantId, userId, id, MacroVisibility.SHARED);
        return update(tenantId, userId, macro, request);
    }

    @Transactional
    public MacroResponse updatePersonal(String tenantId, String userId, String id, MacroRequest request) {
        Macro macro = findOwned(tenantId, userId, id, MacroVisibility.PERSONAL);
        return update(tenantId, userId, macro, request);
    }

    @Transactional
    public void deleteShared(String tenantId, String userId, String id) {
        macroRepository.delete(findOwned(tenantId, userId, id, MacroVisibility.SHARED));
    }

    @Transactional
    public void deletePersonal(String tenantId, String userId, String id) {
        macroRepository.delete(findOwned(tenantId, userId, id, MacroVisibility.PERSONAL));
    }

    @Transactional
    public void recordUsage(String tenantId, String userId, String id) {
        Macro macro = findAccessible(tenantId, userId, id);
        macroRepository.incrementUsage(macro.getId(), LocalDateTime.now());
    }

    // ------------------------------------------------------------------ internals

    private MacroResponse create(String tenantId, String userId, MacroVisibility visibility, MacroRequest request) {
        String ownerId = visibility == MacroVisibility.PERSONAL ? userId : null;
        Macro macro = Macro.builder()
                .tenantId(tenantId)
                .visibility(visibility)
                .ownerId(ownerId)
                .createdBy(userId)
                .build();
        applyRequest(tenantId, macro, request, null);
        macro.setUpdatedBy(userId);
        return mapper.toResponse(macroRepository.save(macro));
    }

    private MacroResponse update(String tenantId, String userId, Macro macro, MacroRequest request) {
        applyRequest(tenantId, macro, request, macro.getId());
        macro.setUpdatedBy(userId);
        return mapper.toResponse(macroRepository.save(macro));
    }

    private void applyRequest(String tenantId, Macro macro, MacroRequest request, String excludeId) {
        if (request == null) {
            throw new AppException(ErrorCode.MACRO_EMPTY);
        }
        String name = normalizeName(request.getName());
        String body = normalizeBody(request.getBody());
        variableService.validate(body);

        Set<String> retainedInboxIds = referencedInboxIds(macro);
        Supplier<Set<String>> tenantInboxIds = memoize(() -> {
            Set<String> allowed = teamInboxRepository.findByTenantIdAndIsArchivedFalse(tenantId).stream()
                    .map(TeamInbox::getId)
                    .collect(Collectors.toCollection(HashSet::new));
            allowed.addAll(retainedInboxIds);
            return allowed;
        });

        List<MacroActionDto> actions = normalizeActions(request.getActions(), tenantInboxIds);
        if (body == null && actions.isEmpty()) {
            throw new AppException(ErrorCode.MACRO_EMPTY);
        }

        if (macroRepository.existsDuplicateName(tenantId, macro.getVisibility(), macro.getOwnerId(), name, excludeId)) {
            throw new AppException(ErrorCode.MACRO_NAME_DUPLICATED);
        }

        Set<String> inboxIds = macro.getVisibility() == MacroVisibility.SHARED
                ? normalizeInboxIds(request.getInboxIds(), tenantInboxIds)
                : new LinkedHashSet<>();

        macro.setName(name);
        macro.setBody(body);
        macro.setActions(new ArrayList<>(actions));
        macro.getInboxes().clear();
        macro.getInboxes().addAll(inboxIds.stream().map(teamInboxRepository::getReferenceById).toList());
    }

    private static Set<String> referencedInboxIds(Macro macro) {
        Set<String> ids = new HashSet<>();
        if (macro.getInboxIds() != null) {
            ids.addAll(macro.getInboxIds());
        }
        if (macro.getActions() != null) {
            for (MacroActionDto action : macro.getActions()) {
                if (action != null && action.getType() == MacroActionType.ASSIGN_TEAM_INBOX && action.getParams() != null) {
                    String inboxId = blankToNull(action.getParams().get("inboxId"));
                    if (inboxId != null) {
                        ids.add(inboxId);
                    }
                }
            }
        }
        return ids;
    }

    private static boolean isUsableInInbox(Macro macro, String inboxId) {
        if (macro.getVisibility() == MacroVisibility.PERSONAL) {
            return true;
        }
        Set<String> scope = macro.getInboxIds();
        return scope == null || scope.isEmpty() || (inboxId != null && scope.contains(inboxId));
    }

    /** Macro shared trong tenant, hoặc macro personal của chính người gọi. Còn lại coi như không tồn tại. */
    private Macro findAccessible(String tenantId, String userId, String id) {
        Macro macro = macroRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.MACRO_NOT_FOUND));
        if (macro.getVisibility() == MacroVisibility.PERSONAL && !Objects.equals(macro.getOwnerId(), userId)) {
            throw new AppException(ErrorCode.MACRO_NOT_FOUND);
        }
        return macro;
    }

    /** Như {@link #findAccessible} nhưng bắt buộc đúng loại, để endpoint /shared không sửa được macro personal và ngược lại. */
    private Macro findOwned(String tenantId, String userId, String id, MacroVisibility expected) {
        Macro macro = findAccessible(tenantId, userId, id);
        if (macro.getVisibility() != expected) {
            throw new AppException(ErrorCode.MACRO_NOT_FOUND);
        }
        return macro;
    }

    private static String normalizeName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new AppException(ErrorCode.MACRO_NAME_REQUIRED);
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new AppException(ErrorCode.MACRO_NAME_TOO_LONG);
        }
        return name;
    }

    private static String normalizeBody(String raw) {
        if (raw == null) {
            return null;
        }
        String body = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (body.isEmpty()) {
            return null;
        }
        if (body.length() > MAX_BODY_LENGTH) {
            throw new AppException(ErrorCode.MACRO_BODY_TOO_LONG);
        }
        return body;
    }

    private static Set<String> normalizeInboxIds(List<String> raw, Supplier<Set<String>> tenantInboxIds) {
        Set<String> result = new LinkedHashSet<>();
        if (raw == null) {
            return result;
        }
        for (String value : raw) {
            String id = blankToNull(value);
            if (id != null) {
                result.add(id);
            }
        }
        if (result.size() > MAX_INBOXES || !tenantInboxIds.get().containsAll(result)) {
            throw new AppException(ErrorCode.MACRO_INVALID_INBOX);
        }
        return result;
    }

    /**
     * Validate và chuẩn hóa action: chỉ giữ param cần thiết của từng loại, mỗi loại assign/status
     * xuất hiện tối đa một lần, không gắn trùng tag.
     */
    private static List<MacroActionDto> normalizeActions(List<MacroActionDto> raw,
                                                         Supplier<Set<String>> tenantInboxIds) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_ACTIONS) {
            throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
        }

        List<MacroActionDto> result = new ArrayList<>();
        Set<MacroActionType> seenTypes = EnumSet.noneOf(MacroActionType.class);
        Set<String> seenTags = new HashSet<>();

        for (MacroActionDto action : raw) {
            if (action == null || action.getType() == null) {
                throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
            }
            MacroActionType type = action.getType();
            if (SINGLE_USE_ACTIONS.contains(type) && !seenTypes.add(type)) {
                throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
            }
            Map<String, String> params = action.getParams() == null ? Map.of() : action.getParams();
            Map<String, String> clean = new HashMap<>();

            switch (type) {
                case ASSIGN_TEAMMATE -> {
                    String agentId = blankToNull(params.get("agentId"));
                    if (agentId != null) {
                        clean.put("agentId", agentId);
                    }
                }
                case ASSIGN_TEAM_INBOX -> {
                    String inboxId = blankToNull(params.get("inboxId"));
                    if (inboxId == null) {
                        throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
                    }
                    if (!tenantInboxIds.get().contains(inboxId)) {
                        throw new AppException(ErrorCode.MACRO_INVALID_INBOX);
                    }
                    clean.put("inboxId", inboxId);
                }
                case ADD_TAG -> {
                    String tagId = blankToNull(params.get("tagId"));
                    if (tagId == null || !seenTags.add(tagId)) {
                        throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
                    }
                    clean.put("tagId", tagId);
                }
                case SET_STATUS -> {
                    String status = blankToNull(params.get("status"));
                    if (!ConversationStatus.RESOLVED.name().equals(status)) {
                        throw new AppException(ErrorCode.MACRO_INVALID_ACTION);
                    }
                    clean.put("status", status);
                }
            }
            result.add(MacroActionDto.builder().type(type).params(clean).build());
        }
        return result;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static <T> Supplier<T> memoize(Supplier<T> delegate) {
        return new Supplier<>() {
            private T value;

            @Override
            public T get() {
                if (value == null) {
                    value = delegate.get();
                }
                return value;
            }
        };
    }
}
