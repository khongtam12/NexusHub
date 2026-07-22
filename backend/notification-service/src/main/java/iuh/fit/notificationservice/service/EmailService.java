package iuh.fit.notificationservice.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Chịu trách nhiệm duy nhất: gửi email qua SMTP.
 *
 * Luồng sử dụng:
 * 1. Caller (InvitationEventListener) chuẩn bị variables (Map).
 * 2. Gọi sendTemplatedEmail() với EmailTemplateType và variables tương ứng.
 * 3. EmailService sẽ render template rồi gửi mail -> không có HTML hardcode ở bất kỳ đâu.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;
    private final EmailTemplateService emailTemplateService;

    /**
     * Render template rồi gửi email HTML.
     *
     * @param to           Địa chỉ email người nhận
     * @param subject      Tiêu đề email
     * @param templateType Loại template (xác định file HTML)
     * @param variables    Các biến động được inject vào template
     */
    public void sendTemplatedEmail(
            String to,
            String subject,
            EmailTemplateType templateType,
            Map<String, Object> variables) throws MessagingException {

        String htmlContent = emailTemplateService.render(templateType, variables);
        sendRawHtml(to, subject, htmlContent);
    }

    /**
     * Gửi email HTML thuần (fallback nếu không dùng template).
     * Không nên gọi trực tiếp từ bên ngoài service này trong hầu hết trường hợp.
     */
    public void sendRawHtml(String to, String subject, String htmlBody) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);

        try {
            mailSender.send(message);
            log.info("Email sent to {}", to);
        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", to, e.getMessage());
            throw new MessagingException("SMTP delivery failed", e);
        }
    }
}
