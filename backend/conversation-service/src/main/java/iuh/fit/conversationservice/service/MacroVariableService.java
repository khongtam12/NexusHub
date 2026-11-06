package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.MacroVariableResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Nguồn duy nhất cho danh sách biến của macro và quy tắc token.
 *
 * <p>Token có dạng {@code {{key}}} hoặc {@code {{key|fallback}}}. Giá trị thật được thay ở frontend
 * lúc chèn macro vào composer; backend chỉ đảm bảo mọi token đều hợp lệ khi lưu.</p>
 */
@Service
public class MacroVariableService {

    static final int MAX_FALLBACK_LENGTH = 100;

    private static final List<MacroVariableResponse> VARIABLES = List.of(
            new MacroVariableResponse("customer_name", "Customer name", "Tên khách hàng của cuộc hội thoại"),
            new MacroVariableResponse("customer_email", "Customer email", "Email khách hàng"),
            new MacroVariableResponse("agent_name", "Agent name", "Tên agent đang trả lời"),
            new MacroVariableResponse("inbox_name", "Team inbox", "Tên team inbox của cuộc hội thoại"),
            new MacroVariableResponse("workspace_name", "Workspace name", "Tên workspace")
    );

    private static final Set<String> KEYS = VARIABLES.stream()
            .map(MacroVariableResponse::key)
            .collect(Collectors.toUnmodifiableSet());

    /** Mọi đoạn nằm giữa {{ và }}. */
    private static final Pattern ANY_TOKEN = Pattern.compile("\\{\\{(.*?)}}", Pattern.DOTALL);

    /** Nội dung hợp lệ bên trong một token: key và fallback tùy chọn (không chứa | { } hoặc xuống dòng). */
    private static final Pattern TOKEN_BODY = Pattern.compile(
            "^\\s*([a-z_]+)\\s*(?:\\|([^|{}\\r\\n]{0," + MAX_FALLBACK_LENGTH + "}))?$");

    public List<MacroVariableResponse> list() {
        return VARIABLES;
    }

    /** Ném {@link ErrorCode#MACRO_INVALID_VARIABLE} nếu có token sai cú pháp hoặc biến không tồn tại. */
    public void validate(String body) {
        if (body == null || body.isEmpty()) {
            return;
        }
        Matcher matcher = ANY_TOKEN.matcher(body);
        while (matcher.find()) {
            Matcher token = TOKEN_BODY.matcher(matcher.group(1));
            if (!token.matches() || !KEYS.contains(token.group(1))) {
                throw new AppException(ErrorCode.MACRO_INVALID_VARIABLE);
            }
        }
    }
}
