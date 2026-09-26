package iuh.fit.notificationservice.service;

/**
 * Enum định danh từng loại email template.
 * Mỗi value tương ứng với tên file HTML trong resources/templates/email/
 *
 * Quy tắc đặt tên: tên của enum (lowercase) phải trùng với tên file template.
 * Ví dụ: INVITATION -> templates/email/invitation.html
 */
public enum EmailTemplateType {

    /** Gửi lời mời tham gia Workspace */
    INVITATION("invitation"),

    /** Chào mừng thành viên mới sau khi chấp nhận lời mời */
    WELCOME("welcome"),

    /** Mã OTP đặt lại mật khẩu (luồng quên mật khẩu và admin gửi thay user) */
    PASSWORD_RESET("password-reset"),
    OTP_VERIFICATION("otp-verification");

    private final String templateName;

    EmailTemplateType(String templateName) {
        this.templateName = templateName;
    }

    /**
     * Trả về đường dẫn đầy đủ tới file template Thymeleaf.
     * Spring sẽ resolve path này thành resources/templates/email/{name}.html
     */
    public String getTemplatePath() {
        return "email/" + templateName;
    }
}
