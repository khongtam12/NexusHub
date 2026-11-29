package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.util.CsvRows;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class CampaignRecipientCsvWriter {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private CampaignRecipientCsvWriter() {
    }

    public static byte[] write(List<OutboundCampaignRecipient> recipients, ZoneId zone) {
        CsvRows csv = new CsvRows();
        csv.line(List.of("contact_id", "contact_name", "address", "status", "skip_reason", "failure_reason",
                "conversation_id", "dispatched_at", "sent_at", "replied_at", "unsubscribed_at"));
        for (OutboundCampaignRecipient recipient : recipients) {
            csv.line(List.of(
                    CsvRows.text(recipient.getContactId()),
                    CsvRows.text(recipient.getContactName()),
                    CsvRows.text(recipient.getAddress()),
                    recipient.getStatus() != null ? recipient.getStatus().name() : "",
                    recipient.getSkipReason() != null ? recipient.getSkipReason().name() : "",
                    failureReason(recipient),
                    CsvRows.text(recipient.getConversationId()),
                    dateTime(recipient.getDispatchedAt(), zone),
                    dateTime(recipient.getSentAt(), zone),
                    dateTime(recipient.getRepliedAt(), zone),
                    dateTime(recipient.getUnsubscribedAt(), zone)));
        }
        return csv.toBytes();
    }

    private static String failureReason(OutboundCampaignRecipient recipient) {
        RecipientFailureReason reason = OutboundCampaignService.publicFailureReason(recipient);
        return reason != null ? reason.name() : "";
    }

    private static String dateTime(Instant value, ZoneId zone) {
        return value == null ? "" : DATE_TIME.format(value.atZone(zone));
    }
}
