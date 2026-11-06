package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.TicketFieldType;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TicketFieldValidatorTest {

    private final TicketFieldValidator validator = new TicketFieldValidator();

    private static TicketFieldDefinition field(String key, String label, TicketFieldType type, boolean required, String... options) {
        return TicketFieldDefinition.builder().key(key).label(label).type(type).required(required)
                .options(new ArrayList<>(List.of(options))).build();
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(expected);
    }

    @Nested
    class Definitions {

        @Test
        void newFieldsGetGeneratedKeysAndExistingKeysAreKept() {
            List<TicketFieldDefinition> existing = List.of(field("f_old", "Mã đơn", TicketFieldType.TEXT, true));

            List<TicketFieldDefinition> result = validator.normalizeDefinitions(List.of(
                    field("f_old", "  Mã đơn hàng ", TicketFieldType.TEXT, true),
                    field(null, "Lý do", TicketFieldType.SELECT, false, " Hàng lỗi ", "Giao sai", "Hàng lỗi"),
                    field("f_fake", "Số tiền", TicketFieldType.NUMBER, false)), existing);

            assertThat(result).extracting(TicketFieldDefinition::getKey).first().isEqualTo("f_old");
            assertThat(result.get(0).getLabel()).isEqualTo("Mã đơn hàng");
            assertThat(result.get(1).getKey()).startsWith("f_").isNotEqualTo("f_old");
            assertThat(result.get(1).getOptions()).containsExactly("Hàng lỗi", "Giao sai");
            assertThat(result.get(2).getKey()).isNotEqualTo("f_fake"); // key lạ coi như trường mới
            assertThat(result.get(0).getOptions()).isEmpty();
        }

        @Test
        void cannotChangeTypeOfExistingField() {
            List<TicketFieldDefinition> existing = List.of(field("f_old", "Số tiền", TicketFieldType.TEXT, false));
            assertError(() -> validator.normalizeDefinitions(
                    List.of(field("f_old", "Số tiền", TicketFieldType.NUMBER, false)), existing),
                    ErrorCode.TICKET_FIELD_TYPE_CHANGED);
        }

        @Test
        void rejectsInvalidDefinitions() {
            assertError(() -> validator.normalizeDefinitions(List.of(field(null, " ", TicketFieldType.TEXT, false)), List.of()),
                    ErrorCode.TICKET_FIELD_INVALID);
            assertError(() -> validator.normalizeDefinitions(List.of(
                    field(null, "A", TicketFieldType.TEXT, false), field(null, "a", TicketFieldType.NUMBER, false)), List.of()),
                    ErrorCode.TICKET_FIELD_INVALID);
            assertError(() -> validator.normalizeDefinitions(List.of(field(null, "Chọn", TicketFieldType.SELECT, false)), List.of()),
                    ErrorCode.TICKET_FIELD_INVALID);
            assertError(() -> validator.normalizeDefinitions(List.of(field(null, "X", null, false)), List.of()),
                    ErrorCode.TICKET_FIELD_INVALID);
            List<TicketFieldDefinition> tooMany = new ArrayList<>();
            for (int i = 0; i <= TicketFieldValidator.MAX_FIELDS; i++) {
                tooMany.add(field(null, "F" + i, TicketFieldType.TEXT, false));
            }
            assertError(() -> validator.normalizeDefinitions(tooMany, List.of()), ErrorCode.TICKET_FIELD_INVALID);
        }
    }

    @Nested
    class Values {

        private final List<TicketFieldDefinition> fields = List.of(
                field("order", "Mã đơn", TicketFieldType.TEXT, true),
                field("amount", "Số tiền", TicketFieldType.NUMBER, false),
                field("reason", "Lý do", TicketFieldType.SELECT, false, "Hàng lỗi", "Giao sai"),
                field("date", "Ngày", TicketFieldType.DATE, false),
                field("repro", "Tái hiện", TicketFieldType.BOOLEAN, false));

        @Test
        void normalizesValidValuesAndDropsUnknownAndBlank() {
            Map<String, Object> raw = new HashMap<>();
            raw.put("order", "  A123 ");
            raw.put("amount", 150000);
            raw.put("reason", "Giao sai");
            raw.put("date", "2026-11-02");
            raw.put("repro", false);
            raw.put("unknown", "x");

            Map<String, Object> result = validator.normalizeValues(fields, raw, true);

            assertThat(result).containsOnly(Map.entry("order", "A123"), Map.entry("amount", 150000),
                    Map.entry("reason", "Giao sai"), Map.entry("date", "2026-11-02"), Map.entry("repro", false));
            assertThat(validator.normalizeValues(fields, Map.of("order", "A", "amount", ""), true)).containsOnlyKeys("order");
        }

        @Test
        void rejectsWrongTypes() {
            assertError(() -> validator.normalizeValues(fields, Map.of("order", "A", "amount", "100"), true), ErrorCode.TICKET_FIELD_VALUE_INVALID);
            assertError(() -> validator.normalizeValues(fields, Map.of("order", "A", "reason", "Khác"), true), ErrorCode.TICKET_FIELD_VALUE_INVALID);
            assertError(() -> validator.normalizeValues(fields, Map.of("order", "A", "date", "02/11/2026"), true), ErrorCode.TICKET_FIELD_VALUE_INVALID);
            assertError(() -> validator.normalizeValues(fields, Map.of("order", "A", "repro", "true"), true), ErrorCode.TICKET_FIELD_VALUE_INVALID);
            assertError(() -> validator.normalizeValues(fields, Map.of("order", "x".repeat(1001)), true), ErrorCode.TICKET_FIELD_VALUE_INVALID);
        }

        @Test
        void requiredFieldsOnlyEnforcedWhenAsked() {
            assertError(() -> validator.normalizeValues(fields, Map.of("amount", 1), true), ErrorCode.TICKET_REQUIRED_FIELDS_MISSING);
            Map<String, Object> lenient = validator.normalizeValues(fields, Map.of("amount", 1), false);
            assertThat(validator.missingRequired(fields, lenient)).containsExactly("order");
            assertThat(validator.missingRequired(fields, null)).containsExactly("order");
        }

        @Test
        void mapValuesKeepsSameLabelAndTypeOnly() {
            List<TicketFieldDefinition> target = List.of(
                    field("t_order", "MÃ ĐƠN", TicketFieldType.TEXT, true),
                    field("t_amount", "Số tiền", TicketFieldType.TEXT, false),           // khác kiểu
                    field("t_reason", "Lý do", TicketFieldType.SELECT, false, "Hàng lỗi"), // lựa chọn cũ không còn
                    field("t_new", "Ghi chú", TicketFieldType.TEXT, false));
            Map<String, Object> values = Map.of("order", "A123", "amount", 5, "reason", "Giao sai");

            assertThat(validator.mapValues(fields, values, target)).containsOnly(Map.entry("t_order", "A123"));
        }
    }
}
