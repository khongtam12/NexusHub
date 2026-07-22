package iuh.fit.notificationservice.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Map;

/**
 * Chịu trách nhiệm render các Thymeleaf email template thành chuỗi HTML.
 *
 * Nguyên tắc sử dụng:
 * - Chỉ truyền templateType và variables vào đây.
 * - Kết quả trả về là HTML string sẵn sàng gửi qua SMTP.
 * - EmailService KHÔNG tự build HTML, mà gọi vào service này trước.
 */
@Service
@RequiredArgsConstructor
public class EmailTemplateService {

    private final TemplateEngine templateEngine;

    /**
     * Render một email template với các biến động.
     *
     * @param type      Loại template (xác định file HTML nào sẽ được dùng)
     * @param variables Map chứa các biến sẽ được inject vào template
     *                  Ví dụ: {"inviteLink": "...", "invitedBy": "..."}
     * @return HTML string đã được render đầy đủ
     */
    public String render(EmailTemplateType type, Map<String, Object> variables) {
        Context context = new Context();
        context.setVariables(variables);
        return templateEngine.process(type.getTemplatePath(), context);
    }
}
