package iuh.fit.notificationservice.email.filter;

import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class EmailInboundFilterTest {

    private EmailInboundFilter filter;

    @BeforeEach
    void setUp() {
        filter = new EmailInboundFilter();
        for (String flag : new String[]{"ignoreBounce", "ignoreNoReply", "ignoreMailingList", "ignoreAutomated",
                "ignoreNewsletter", "ignoreSocial", "ignoreSpam"}) {
            ReflectionTestUtils.setField(filter, flag, true);
        }
        ReflectionTestUtils.setField(filter, "noReplySenders", "noreply,no-reply,donotreply,do-not-reply");
        ReflectionTestUtils.setField(filter, "blockedSenders", "");
        ReflectionTestUtils.setField(filter, "blockedDomains", "mailchimp.com,sendgrid.net,brevo.com");
        ReflectionTestUtils.setField(filter, "socialDomains", "facebookmail.com,linkedin.com");
    }

    private static Function<String, String> gmailHeaders(Map<String, String> headers) {
        Map<String, String> lower = new HashMap<>();
        headers.forEach((name, value) -> lower.put(name.toLowerCase(Locale.ROOT), value));
        return name -> lower.get(name.toLowerCase(Locale.ROOT));
    }

    private static EmailInboundEvent email(String from, String subject) {
        return EmailInboundEvent.builder().from(from).fromAddress(from).subject(subject).build();
    }

    @Test
    void outOfOfficeIsIgnoredAsAutomated() {
        EmailFilterDecision decision = filter.decide(
                gmailHeaders(Map.of("auto-submitted", "auto-replied")),
                email("khach@example.com", "Vắng mặt"));

        assertThat(decision).isEqualTo(EmailFilterDecision.IGNORE_AUTOMATED);
    }

    @Test
    void bulkPrecedenceIsIgnored() {
        assertThat(filter.decide(gmailHeaders(Map.of("Precedence", "bulk")), email("khach@example.com", "Hi")))
                .isEqualTo(EmailFilterDecision.IGNORE_AUTOMATED);
    }

    @Test
    void bounceIsIgnored() {
        assertThat(filter.decide(gmailHeaders(Map.of("X-Failed-Recipients", "a@b.com")),
                email("mailer-daemon@googlemail.com", "Delivery Status Notification (Failure)")))
                .isEqualTo(EmailFilterDecision.IGNORE_BOUNCE);
    }

    @Test
    void mailingListIsIgnored() {
        assertThat(filter.decide(gmailHeaders(Map.of("List-Unsubscribe", "<mailto:u@list.com>")),
                email("news@shop.com", "Ưu đãi")))
                .isEqualTo(EmailFilterDecision.IGNORE_NEWSLETTER);
    }

    @Test
    void noReplySenderIsIgnored() {
        assertThat(filter.decide(gmailHeaders(Map.of()), email("noreply@service.com", "Receipt")))
                .isEqualTo(EmailFilterDecision.IGNORE_AUTOMATED);
    }

    @Test
    void regularCustomerEmailIsProcessed() {
        assertThat(filter.decide(gmailHeaders(Map.of("Auto-Submitted", "no")),
                email("Lan <lan@example.com>", "Cần hỗ trợ đơn hàng")))
                .isEqualTo(EmailFilterDecision.PROCESS);
    }
}
