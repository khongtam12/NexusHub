package iuh.fit.notificationservice.email.filter;

import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import jakarta.mail.Message;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

@Slf4j
@Component
public class EmailInboundFilter {
    @Value("${email.inbound.ignore.bounce:true}")
    private boolean ignoreBounce;

    @Value("${email.inbound.ignore.no-reply:true}")
    private boolean ignoreNoReply;

    @Value("${email.inbound.ignore.mailing-list:true}")
    private boolean ignoreMailingList;

    @Value("${email.inbound.ignore.automated:true}")
    private boolean ignoreAutomated;

    @Value("${email.inbound.ignore.newsletter:true}")
    private boolean ignoreNewsletter;

    @Value("${email.inbound.ignore.social:true}")
    private boolean ignoreSocial;

    @Value("${email.inbound.ignore.spam:true}")
    private boolean ignoreSpam;

    @Value("${email.inbound.no-reply-senders:noreply,no-reply,donotreply,do-not-reply}")
    private String noReplySenders;

    @Value("${email.inbound.blocked-senders:}")
    private String blockedSenders;

    @Value("${email.inbound.blocked-domains:mailchimp.com,sendgrid.net,brevo.com}")
    private String blockedDomains;

    @Value("${email.inbound.social-domains:facebookmail.com,linkedin.com,twitter.com,x.com,instagram.com,tiktok.com,youtube.com,pinterest.com}")
    private String socialDomains;

    public EmailFilterDecision decide(Message message, EmailInboundEvent event) {
        return decide(name -> firstHeader(message, name), event);
    }

    public EmailFilterDecision decide(Function<String, String> headers, EmailInboundEvent event) {
        String from = normalize(firstNonBlank(event.getFromAddress(), event.getFrom()));
        String subject = normalize(event.getSubject());

        if (ignoreBounce && isBounce(headers, from, subject)) {
            return EmailFilterDecision.IGNORE_BOUNCE;
        }

        if (ignoreSpam && isSpam(headers)) {
            return EmailFilterDecision.IGNORE_SPAM;
        }

        if (isBlockedSender(from)) {
            return EmailFilterDecision.IGNORE_BLOCKED_SENDER;
        }

        if (ignoreAutomated && isAutomated(headers, from, subject)) {
            return EmailFilterDecision.IGNORE_AUTOMATED;
        }

        if (ignoreNewsletter && isNewsletter(headers, subject)) {
            return EmailFilterDecision.IGNORE_NEWSLETTER;
        }

        if (ignoreSocial && isSocialSender(from)) {
            return EmailFilterDecision.IGNORE_SOCIAL;
        }

        return EmailFilterDecision.PROCESS;
    }

    private boolean isBlockedDomain(String from) {
        String domain = extractDomain(from);

        if (domain.isBlank()) {
            return false;
        }

        return splitCsv(blockedDomains).stream()
                .anyMatch(blocked ->
                        domain.equals(blocked)
                                || domain.endsWith("." + blocked));
    }

    private String extractDomain(String from) {
        String email = extractEmailAddress(from);

        int atIndex = email.lastIndexOf("@");
        if (atIndex < 0 || atIndex == email.length() - 1) {
            return "";
        }

        return email.substring(atIndex + 1).toLowerCase(Locale.ROOT);
    }

    private String extractEmailAddress(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }

        String trimmed = value.trim();

        int start = trimmed.indexOf("<");
        int end = trimmed.indexOf(">");

        if (start >= 0 && end > start) {
            return trimmed.substring(start + 1, end).trim().toLowerCase(Locale.ROOT);
        }

        return trimmed.toLowerCase(Locale.ROOT);
    }

    private boolean isNewsletter(Function<String, String> headers, String subject) {
        String listUnsubscribe = headers.apply("List-Unsubscribe");
        String listId = headers.apply("List-ID");
        String listPost = headers.apply("List-Post");

        if (ignoreMailingList
                && (listUnsubscribe != null
                || listId != null
                || listPost != null)) {
            return true;
        }

        return containsIgnoreCase(subject, "newsletter")
                || containsIgnoreCase(subject, "weekly digest")
                || containsIgnoreCase(subject, "daily digest")
                || containsIgnoreCase(subject, "unsubscribe");
    }

    private boolean isBlockedSender(String from) {
        String email = extractEmailAddress(from);
        return splitCsv(blockedSenders).stream()
                .anyMatch(blocked -> email.equals(blocked))
                || isBlockedDomain(from);
    }

    private boolean isSocialSender(String from) {
        String domain = extractDomain(from);

        if (domain.isBlank()) {
            return false;
        }

        return splitCsv(socialDomains).stream()
                .anyMatch(socialDomain ->
                        domain.equals(socialDomain)
                                || domain.endsWith("." + socialDomain));
    }

    private boolean isBounce(Function<String, String> headers, String from, String subject) {
        String failedRecipients = headers.apply("X-Failed-Recipients");
        String contentType = headers.apply("Content-Type");
        String autoSubmitted = headers.apply("Auto-Submitted");

        if (failedRecipients != null && !failedRecipients.isBlank()) {
            return true;
        }

        if (containsIgnoreCase(contentType, "multipart/report")
                && containsIgnoreCase(contentType, "delivery-status")) {
            return true;
        }

        if (containsIgnoreCase(from, "mailer-daemon")
                || containsIgnoreCase(from, "postmaster")
                || containsIgnoreCase(from, "mail delivery subsystem")) {
            return true;
        }

        if (containsIgnoreCase(subject, "delivery status notification")
                || containsIgnoreCase(subject, "undelivered mail returned")
                || containsIgnoreCase(subject, "delivery failure")
                || containsIgnoreCase(subject, "mail delivery failed")) {
            return true;
        }

        return containsIgnoreCase(autoSubmitted, "auto-replied")
                && containsIgnoreCase(subject, "failure");
    }

    private boolean isAutomated(Function<String, String> headers, String from, String subject) {
        String autoSubmitted = headers.apply("Auto-Submitted");
        String precedence = headers.apply("Precedence");
        String autoResponseSuppress = headers.apply("X-Auto-Response-Suppress");

        if (autoSubmitted != null && !autoSubmitted.equalsIgnoreCase("no")) {
            return true;
        }

        if (containsIgnoreCase(precedence, "bulk")
                || containsIgnoreCase(precedence, "junk")
                || containsIgnoreCase(precedence, "list")) {
            return true;
        }

        if (autoResponseSuppress != null && !autoResponseSuppress.isBlank()) {
            return true;
        }

        if (ignoreNoReply && containsAny(from, splitCsv(noReplySenders))) {
            return true;
        }

        return false;
    }

    private boolean containsAny(String value, List<String> tokens) {
        if (value == null || value.isBlank()) {
            return false;
        }

        String normalizedValue = normalize(value);

        for (String token : tokens) {
            String normalizedToken = normalize(token);
            if (!normalizedToken.isBlank() && normalizedValue.contains(normalizedToken)) {
                return true;
            }
        }

        return false;
    }

    private List<String> splitCsv(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }

        return Arrays.stream(value.split(","))
                .map(this::normalize)
                .filter(item -> !item.isBlank())
                .toList();
    }

    private String normalize(String domain) {
        return domain == null ? "" : domain.trim().toLowerCase(Locale.ROOT);

    }

    private boolean isSpam(Function<String, String> headers) {
        String spamFlag = headers.apply("X-Spam-Flag");
        String spamStatus = headers.apply("X-Spam-Status");
        return containsIgnoreCase(spamFlag, "yes")
                || containsIgnoreCase(spamFlag, "true")
                || containsIgnoreCase(spamStatus, "yes")
                || containsIgnoreCase(spamStatus, "true");
    }

    private boolean containsIgnoreCase(String value, String token) {
        return value != null
                && token != null
                && value.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT));
    }

    private String firstHeader(Message message, String name) {
        try {
            String[] value = message.getHeader(name);
            if (value == null || value.length == 0) {
                return null;
            }
            return value[0];
        } catch (Exception e) {
            log.debug("[EmailInboundFilter] Cannot read header {}: {}", name, e.getMessage());
            return null;
        }

    }

    private String firstNonBlank(String first, String fallback) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return fallback == null ? "" : fallback;
    }
}
