package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TicketFieldType;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Quy tắc của trường tuỳ chỉnh theo loại ticket: định nghĩa trường (key cố định, không đổi kiểu)
 * và giá trị (đúng kiểu, trường bắt buộc, chuyển giá trị khi đổi loại ticket).
 */
@Component
public class TicketFieldValidator {

    static final int MAX_FIELDS = 30;
    static final int MAX_LABEL_LENGTH = 100;
    static final int MAX_OPTIONS = 50;
    static final int MAX_OPTION_LENGTH = 100;
    static final int MAX_TEXT_LENGTH = 1000;

    // ------------------------------------------------------------------ định nghĩa trường

    /**
     * Chuẩn hoá danh sách trường khi tạo/sửa loại ticket. Trường có key trùng với trường cũ được giữ key
     * và không được đổi kiểu; trường mới (key trống hoặc không có trong danh sách cũ) được sinh key mới.
     */
    public List<TicketFieldDefinition> normalizeDefinitions(List<TicketFieldDefinition> incoming,
                                                            List<TicketFieldDefinition> existing) {
        if (incoming == null || incoming.isEmpty()) {
            return new ArrayList<>();
        }
        if (incoming.size() > MAX_FIELDS) {
            throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
        }
        Map<String, TicketFieldDefinition> existingByKey = new HashMap<>();
        if (existing != null) {
            existing.forEach(field -> existingByKey.put(field.getKey(), field));
        }

        List<TicketFieldDefinition> result = new ArrayList<>();
        Set<String> labels = new HashSet<>();
        Set<String> keys = new HashSet<>();
        for (TicketFieldDefinition field : incoming) {
            if (field == null || field.getType() == null) {
                throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
            }
            String label = field.getLabel() == null ? "" : field.getLabel().trim();
            if (label.isEmpty() || label.length() > MAX_LABEL_LENGTH || !labels.add(label.toLowerCase(Locale.ROOT))) {
                throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
            }

            String key = field.getKey() == null ? "" : field.getKey().trim();
            TicketFieldDefinition previous = existingByKey.get(key);
            if (previous == null) {
                key = newKey();
            } else if (previous.getType() != field.getType()) {
                throw new AppException(ErrorCode.TICKET_FIELD_TYPE_CHANGED);
            }
            if (!keys.add(key)) {
                throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
            }

            result.add(TicketFieldDefinition.builder()
                    .key(key)
                    .label(label)
                    .type(field.getType())
                    .required(field.isRequired())
                    .options(field.getType() == TicketFieldType.SELECT ? normalizeOptions(field.getOptions()) : new ArrayList<>())
                    .build());
        }
        return result;
    }

    private static List<String> normalizeOptions(List<String> raw) {
        LinkedHashSet<String> options = new LinkedHashSet<>();
        if (raw != null) {
            for (String option : raw) {
                String value = option == null ? "" : option.trim();
                if (value.isEmpty() || value.length() > MAX_OPTION_LENGTH) {
                    throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
                }
                options.add(value);
            }
        }
        if (options.isEmpty() || options.size() > MAX_OPTIONS) {
            throw new AppException(ErrorCode.TICKET_FIELD_INVALID);
        }
        return new ArrayList<>(options);
    }

    private static String newKey() {
        return "f_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    // ------------------------------------------------------------------ giá trị

    /**
     * Kiểm tra và chuẩn hoá giá trị theo định nghĩa trường: bỏ key không còn trong định nghĩa,
     * bỏ giá trị rỗng, sai kiểu thì báo lỗi.
     *
     * @param requireAll true thì mọi trường bắt buộc phải có giá trị (agent tạo/sửa); false khi tạo tự động.
     */
    public Map<String, Object> normalizeValues(List<TicketFieldDefinition> definitions, Map<String, Object> raw,
                                               boolean requireAll) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> input = raw == null ? Map.of() : raw;
        for (TicketFieldDefinition field : definitions == null ? List.<TicketFieldDefinition>of() : definitions) {
            Object value = normalizeValue(field, input.get(field.getKey()));
            if (value != null) {
                result.put(field.getKey(), value);
            }
        }
        if (requireAll && !missingRequired(definitions, result).isEmpty()) {
            throw new AppException(ErrorCode.TICKET_REQUIRED_FIELDS_MISSING);
        }
        return result;
    }

    /** Key các trường bắt buộc chưa có giá trị. */
    public List<String> missingRequired(List<TicketFieldDefinition> definitions, Map<String, Object> values) {
        if (definitions == null) {
            return List.of();
        }
        Map<String, Object> current = values == null ? Map.of() : values;
        return definitions.stream()
                .filter(TicketFieldDefinition::isRequired)
                .map(TicketFieldDefinition::getKey)
                .filter(key -> current.get(key) == null)
                .toList();
    }

    /**
     * Chuyển giá trị sang loại ticket mới: giữ giá trị của trường cùng tên (không phân biệt hoa thường)
     * và cùng kiểu, và còn hợp lệ với định nghĩa mới; các trường khác để trống.
     */
    public Map<String, Object> mapValues(List<TicketFieldDefinition> from, Map<String, Object> values,
                                         List<TicketFieldDefinition> to) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (from == null || to == null || values == null) {
            return result;
        }
        Map<String, TicketFieldDefinition> fromByLabel = new HashMap<>();
        from.forEach(field -> fromByLabel.put(field.getLabel().toLowerCase(Locale.ROOT), field));
        for (TicketFieldDefinition target : to) {
            TicketFieldDefinition source = fromByLabel.get(target.getLabel().toLowerCase(Locale.ROOT));
            if (source == null || source.getType() != target.getType() || values.get(source.getKey()) == null) {
                continue;
            }
            try {
                Object value = normalizeValue(target, values.get(source.getKey()));
                if (value != null) {
                    result.put(target.getKey(), value);
                }
            } catch (AppException ignored) {
                // Ví dụ lựa chọn cũ không còn trong trường chọn của loại mới: để trống.
            }
        }
        return result;
    }

    private static Object normalizeValue(TicketFieldDefinition field, Object raw) {
        if (raw == null || (raw instanceof String s && s.isBlank())) {
            return null;
        }
        return switch (field.getType()) {
            case TEXT -> {
                if (!(raw instanceof String s) || s.trim().length() > MAX_TEXT_LENGTH) {
                    throw invalid();
                }
                yield s.trim();
            }
            case NUMBER -> {
                if (!(raw instanceof Number n) || !Double.isFinite(n.doubleValue())) {
                    throw invalid();
                }
                yield n;
            }
            case SELECT -> {
                if (!(raw instanceof String s) || !field.getOptions().contains(s.trim())) {
                    throw invalid();
                }
                yield s.trim();
            }
            case DATE -> {
                if (!(raw instanceof String s)) {
                    throw invalid();
                }
                try {
                    yield LocalDate.parse(s.trim()).toString();
                } catch (DateTimeParseException e) {
                    throw invalid();
                }
            }
            case BOOLEAN -> {
                if (!(raw instanceof Boolean b)) {
                    throw invalid();
                }
                yield b;
            }
        };
    }

    private static AppException invalid() {
        return new AppException(ErrorCode.TICKET_FIELD_VALUE_INVALID);
    }
}
