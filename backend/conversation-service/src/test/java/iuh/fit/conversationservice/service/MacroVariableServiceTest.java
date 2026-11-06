package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MacroVariableServiceTest {

    private final MacroVariableService service = new MacroVariableService();

    @Test
    void listsMvpVariables() {
        assertThat(service.list())
                .extracting(v -> v.key())
                .containsExactly("customer_name", "customer_email", "agent_name", "inbox_name", "workspace_name");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Plain text without variables",
            "Chào {{customer_name}}!",
            "Chào {{customer_name|bạn}}, mình là {{ agent_name }}.",
            "Fallback rỗng {{customer_name|}}",
            "Xem https://help.example.com/a?b=c nhé",
            "Dấu ngoặc đơn lẻ { và } vẫn hợp lệ",
            "Mở {{ nhưng không đóng"
    })
    void acceptsValidBodies(String body) {
        assertThatCode(() -> service.validate(body)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{{unknown_var}}",
            "{{Customer_Name}}",
            "{{}}",
            "{{customer_name|a|b}}",
            "{{customer_name|có\nxuống dòng}}",
            "{{customer_name}} và {{order_id}}"
    })
    void rejectsInvalidTokens(String body) {
        assertThatThrownBy(() -> service.validate(body))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.MACRO_INVALID_VARIABLE);
    }

    @Test
    void rejectsFallbackLongerThanLimit() {
        String body = "{{customer_name|" + "x".repeat(MacroVariableService.MAX_FALLBACK_LENGTH + 1) + "}}";
        assertThatThrownBy(() -> service.validate(body)).isInstanceOf(AppException.class);
    }

    @Test
    void ignoresNullAndEmpty() {
        assertThatCode(() -> service.validate(null)).doesNotThrowAnyException();
        assertThatCode(() -> service.validate("")).doesNotThrowAnyException();
    }
}
