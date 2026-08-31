package iuh.fit.contactservice.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import iuh.fit.contactservice.model.SegmentRule;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Bien dich cay SegmentRule (AND/OR + la FIELD/ATTRIBUTE/TAG) sang native SQL
 * WHERE fragment + tham so tuong ung. Vua validate vua compile trong 1 luot
 * duyet cay - khong tach validator rieng.
 *
 * An toan SQL injection: field/comparator luon tra whitelist truoc khi dung,
 * moi gia tri nguoi dung nhap (bao gom ca key nam trong JSON literal) luon
 * duoc tham so hoa qua "?", khong bao gio noi suy truc tiep vao chuoi SQL.
 */
public final class SegmentQueryBuilder {

    public record SqlFragment(String sql, List<Object> params) {}

    private static final Set<String> FIELD_COMPARATORS = Set.of(
            "EQUALS", "NOT_EQUALS", "CONTAINS", "GREATER_THAN", "LESS_THAN");
    private static final Set<String> ATTRIBUTE_COMPARATORS = Set.of(
            "EQUALS", "NOT_EQUALS", "IS_SET", "IS_NOT_SET", "CONTAINS", "GREATER_THAN", "LESS_THAN");

    /** Chi cho phep ky tu an toan de noi suy truc tiep vao bieu thuc SQL "custom_attributes->>'key'"
     * (nhanh GREATER_THAN/LESS_THAN khong tham so hoa duoc key qua "?" nhu cac nhanh khac). */
    private static final Pattern SAFE_ATTRIBUTE_KEY = Pattern.compile("^[a-z0-9_]+$");

    private SegmentQueryBuilder() {
    }

    public static SqlFragment build(SegmentRule rule, Map<String, SegmentFieldRegistry.FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper objectMapper, Map<String, String> attributeDataTypes) {
        if (rule == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule must not be null");
        }
        if (rule.getConditions() != null) {
            return buildGroup(rule, fieldRegistry, tagMatchedIds, objectMapper, attributeDataTypes);
        }
        return buildLeaf(rule, fieldRegistry, tagMatchedIds, objectMapper, attributeDataTypes);
    }

    private static SqlFragment buildGroup(SegmentRule rule, Map<String, SegmentFieldRegistry.FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper om, Map<String, String> attributeDataTypes) {
        if (!"AND".equals(rule.getOperator()) && !"OR".equals(rule.getOperator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid group operator: " + rule.getOperator());
        }
        if (rule.getConditions().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Group node must have at least 1 condition");
        }
        List<Object> params = new ArrayList<>();
        String joiner = " " + rule.getOperator() + " ";
        String sql = rule.getConditions().stream()
                .map(child -> {
                    SqlFragment f = build(child, fieldRegistry, tagMatchedIds, om, attributeDataTypes);
                    params.addAll(f.params());
                    return "(" + f.sql() + ")";
                })
                .collect(Collectors.joining(joiner));
        return new SqlFragment(sql, params);
    }

    private static SqlFragment buildLeaf(SegmentRule rule, Map<String, SegmentFieldRegistry.FieldMeta> fieldRegistry,
            Map<String, List<String>> tagMatchedIds, ObjectMapper om, Map<String, String> attributeDataTypes) {
        return switch (rule.getType() == null ? "" : rule.getType()) {
            case "FIELD" -> buildFieldLeaf(rule, fieldRegistry);
            case "ATTRIBUTE" -> buildAttributeLeaf(rule, om, attributeDataTypes);
            case "TAG" -> buildTagLeaf(rule, tagMatchedIds);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid node: missing operator/type");
        };
    }

    private static SqlFragment buildFieldLeaf(SegmentRule rule, Map<String, SegmentFieldRegistry.FieldMeta> fieldRegistry) {
        SegmentFieldRegistry.FieldMeta meta = fieldRegistry.get(rule.getField());
        if (meta == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown field: " + rule.getField());
        }
        if (!FIELD_COMPARATORS.contains(rule.getComparator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comparator for FIELD: " + rule.getComparator());
        }
        Object boundValue = coerceFieldValue(meta, rule.getValue());
        String op = switch (rule.getComparator()) {
            case "EQUALS" -> "=";
            case "NOT_EQUALS" -> "<>";
            case "GREATER_THAN" -> ">";
            case "LESS_THAN" -> "<";
            case "CONTAINS" -> "LIKE";
            default -> throw new IllegalStateException();
        };
        if ("CONTAINS".equals(rule.getComparator())) {
            boundValue = "%" + boundValue + "%";
        }
        return new SqlFragment(meta.column() + " " + op + " ?", List.of(boundValue));
    }

    private static Object coerceFieldValue(SegmentFieldRegistry.FieldMeta meta, Object rawValue) {
        if (meta.javaType() == LocalDateTime.class && rawValue instanceof String s) {
            return resolveRelativeOrLiteralDate(s);
        }
        return rawValue;
    }

    private static LocalDateTime resolveRelativeOrLiteralDate(String s) {
        if ("NOW".equals(s)) {
            return LocalDateTime.now();
        }
        if (s.startsWith("NOW-")) {
            String rest = s.substring(4);
            if (rest.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid relative date: " + s);
            }
            char unit = rest.charAt(rest.length() - 1);
            long amount;
            try {
                amount = Long.parseLong(rest.substring(0, rest.length() - 1));
            } catch (NumberFormatException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid relative date: " + s);
            }
            return switch (unit) {
                case 'd' -> LocalDateTime.now().minusDays(amount);
                case 'h' -> LocalDateTime.now().minusHours(amount);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid relative date unit: " + unit);
            };
        }
        try {
            return LocalDateTime.parse(s);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date value: " + s);
        }
    }

    private static SqlFragment buildAttributeLeaf(SegmentRule rule, ObjectMapper om, Map<String, String> attributeDataTypes) {
        if (rule.getKey() == null || rule.getKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ATTRIBUTE node requires 'key'");
        }
        if (!ATTRIBUTE_COMPARATORS.contains(rule.getComparator())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comparator for ATTRIBUTE: " + rule.getComparator());
        }
        if ("GREATER_THAN".equals(rule.getComparator()) || "LESS_THAN".equals(rule.getComparator())) {
            return buildAttributeRangeLeaf(rule, attributeDataTypes);
        }
        try {
            return switch (rule.getComparator()) {
                case "IS_SET" -> new SqlFragment("jsonb_exists(custom_attributes, ?)", List.of(rule.getKey()));
                case "IS_NOT_SET" -> new SqlFragment("NOT jsonb_exists(custom_attributes, ?)", List.of(rule.getKey()));
                case "EQUALS" -> new SqlFragment("custom_attributes @> ?::jsonb",
                        List.of(om.writeValueAsString(Map.of(rule.getKey(), rule.getValue()))));
                case "NOT_EQUALS" -> new SqlFragment("NOT (custom_attributes @> ?::jsonb)",
                        List.of(om.writeValueAsString(Map.of(rule.getKey(), rule.getValue()))));
                case "CONTAINS" -> new SqlFragment("jsonb_extract_path_text(custom_attributes, ?) LIKE ?",
                        List.of(rule.getKey(), "%" + rule.getValue() + "%"));
                default -> throw new IllegalStateException();
            };
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attribute value: " + e.getMessage());
        }
    }

    /**
     * GREATER_THAN/LESS_THAN cho ATTRIBUTE chi ho tro dataType NUMBER/DATE (can CAST
     * dung kieu). Khac cac nhanh khac, "key" o day duoc noi suy truc tiep vao bieu thuc
     * SQL "custom_attributes->>'key'" (khong the tham so hoa qua "?" nhu 1 gia tri JSON) -
     * BAT BUOC validate whitelist ky tu truoc, khong duoc tin key da hop le tu FE.
     */
    private static SqlFragment buildAttributeRangeLeaf(SegmentRule rule, Map<String, String> attributeDataTypes) {
        if (!SAFE_ATTRIBUTE_KEY.matcher(rule.getKey()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attribute key: " + rule.getKey());
        }
        String dataType = attributeDataTypes.get(rule.getKey());
        String op = "GREATER_THAN".equals(rule.getComparator()) ? ">" : "<";
        String column = "custom_attributes->>'" + rule.getKey() + "'";
        return switch (dataType == null ? "" : dataType) {
            case "NUMBER" -> new SqlFragment("(" + column + ")::numeric " + op + " ?", List.of(rule.getValue()));
            case "DATE" -> new SqlFragment("(" + column + ")::date " + op + " ?",
                    List.of(resolveAttributeDateValue(String.valueOf(rule.getValue()))));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "GREATER_THAN/LESS_THAN chi ap dung cho attribute kieu NUMBER hoac DATE, key='" + rule.getKey() + "'");
        };
    }

    /** AttributeValueInput (FE) gui gia tri "YYYY-MM-DD" (khong co gio) cho DATE attribute -
     * khac voi FIELD date (LocalDateTime) nen khong dung chung resolveRelativeOrLiteralDate
     * cho nhanh literal; van tai su dung no cho cu phap tuong doi "NOW"/"NOW-30d". */
    private static LocalDate resolveAttributeDateValue(String s) {
        if ("NOW".equals(s) || s.startsWith("NOW-")) {
            return resolveRelativeOrLiteralDate(s).toLocalDate();
        }
        try {
            return LocalDate.parse(s);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date value: " + s);
        }
    }

    private static SqlFragment buildTagLeaf(SegmentRule rule, Map<String, List<String>> tagMatchedIds) {
        if (rule.getTagId() == null || rule.getTagId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TAG node requires 'tagId'");
        }
        List<String> ids = tagMatchedIds.getOrDefault(rule.getTagId(), List.of());
        if (ids.isEmpty()) {
            return new SqlFragment("1 = 0", List.of());
        }
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(", "));
        return new SqlFragment("id IN (" + placeholders + ")", new ArrayList<>(ids));
    }
}
