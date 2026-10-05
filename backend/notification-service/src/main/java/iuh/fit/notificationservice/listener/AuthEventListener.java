package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.dto.event.SendOtpEvent;
import iuh.fit.notificationservice.service.EmailService;
import iuh.fit.notificationservice.service.EmailTemplateType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthEventListener {
    private static final String PASSWORD_RESET_PURPOSE = "PASSWORD_RESET";

    private final EmailService emailService;
    @RabbitListener(queues = "auth.otp")
    public void handleOtpEvent(SendOtpEvent event){
        String email=event.getEmail();
        String otpCode=event.getOtpCode();
        String name=event.getName();
        boolean passwordReset = PASSWORD_RESET_PURPOSE.equals(event.getPurpose());
        try {
            System.out.println("Email: "+email);
            emailService.sendTemplatedEmail(email,
                    (passwordReset ? "Mã đặt lại mật khẩu NexusHub: " : "Mã xác thực tài khoản NexusHub: ") + otpCode,
                    passwordReset ? EmailTemplateType.PASSWORD_RESET : EmailTemplateType.OTP_VERIFICATION,
                    Map.of("name",name, "otpCode",otpCode)
                    );
            log.info("Đã gửi email OTP cho email: {}",email);
        } catch (Exception e) {
            log.error("Thất bại khi gửi email OTP cho {}: {}",name,e.getMessage());
        }
    }
}
