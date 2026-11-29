package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.service.EmailTemplateRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.HashMap;
import java.util.Map;

@Component
public class CampaignContentRenderer {

    private final EmailTemplateRenderer templateRenderer;
    private final String publicWebUrl;

    public CampaignContentRenderer(EmailTemplateRenderer templateRenderer,
            @Value("${app.public-web-url:http://localhost:3000}") String publicWebUrl) {
        this.templateRenderer = templateRenderer;
        this.publicWebUrl = publicWebUrl.endsWith("/") ? publicWebUrl.substring(0, publicWebUrl.length() - 1)
                : publicWebUrl;
    }

    public record EmailContent(String subject, String html, String text) {
    }

    public String renderText(String template, OutboundCampaignRecipient recipient) {
        return templateRenderer.render(template, variables(recipient, false)).trim();
    }

    public EmailContent renderEmail(String subject, String bodyHtml, OutboundCampaignRecipient recipient) {
        return renderEmail(subject, bodyHtml, recipient, true);
    }

    public EmailContent renderEmail(String subject, String bodyHtml, OutboundCampaignRecipient recipient,
            boolean showAttribution) {
        String renderedSubject = templateRenderer.render(subject, variables(recipient, false)).trim();
        String html = templateRenderer.render(bodyHtml, variables(recipient, true));
        String unsubscribeUrl = recipient.getUnsubscribeToken() == null ? null
                : publicWebUrl + "/unsubscribe/" + recipient.getUnsubscribeToken();
        String attributionHtml = showAttribution ? " &middot; Powered by <strong>NexusHub</strong>" : "";
        String footerHtml;
        if (unsubscribeUrl != null) {
            footerHtml = "<p style=\"margin-top:24px;font-size:12px;color:#6b7280\">"
                    + "Don't want to receive these emails anymore? <a href=\"" + unsubscribeUrl + "\">Unsubscribe</a>"
                    + attributionHtml + "</p>";
        } else if (showAttribution) {
            footerHtml = "<p style=\"margin-top:24px;font-size:12px;color:#6b7280\">Powered by <strong>NexusHub</strong></p>";
        } else {
            footerHtml = "";
        }
        StringBuilder textBuilder = new StringBuilder(toPlainText(html));
        if (unsubscribeUrl != null) {
            textBuilder.append("\n\nUnsubscribe: ").append(unsubscribeUrl);
        }
        if (showAttribution) {
            textBuilder.append("\nPowered by NexusHub");
        }
        return new EmailContent(renderedSubject, html + footerHtml, textBuilder.toString());
    }

    private Map<String, String> variables(OutboundCampaignRecipient recipient, boolean escapeHtml) {
        Map<String, String> values = new HashMap<>();
        values.put("contact.name", value(recipient.getContactName(), escapeHtml));
        values.put("contact.email", recipient.getAddress() != null && recipient.getAddress().contains("@")
                ? value(recipient.getAddress(), escapeHtml) : "");
        values.put("contact.company", value(recipient.getContactCompany(), escapeHtml));
        return values;
    }

    private static String value(String raw, boolean escapeHtml) {
        if (raw == null) {
            return "";
        }
        return escapeHtml ? HtmlUtils.htmlEscape(raw) : raw;
    }

    static String toPlainText(String html) {
        if (html == null) {
            return "";
        }
        String text = html.replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|div|li|h[1-6])>", "\n")
                .replaceAll("<[^>]+>", "");
        return HtmlUtils.htmlUnescape(text).replaceAll("\n{3,}", "\n\n").trim();
    }
}
