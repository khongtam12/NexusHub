package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.dto.response.report.OutboundReportCampaign;
import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeDay;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import iuh.fit.conversationservice.util.CsvRows;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

public final class ReportCsvWriter {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ReportCsvWriter() {
    }

    public static byte[] agents(List<ReportAgentPerformance> rows) {
        CsvRows csv = new CsvRows();
        csv.line(List.of("agent_id", "name", "email", "assigned", "resolved", "transferred_away",
                "median_first_response_seconds", "first_response_sample_size"));
        for (ReportAgentPerformance row : rows) {
            csv.line(List.of(
                    text(row.getAgentId()),
                    text(row.getName()),
                    text(row.getEmail()),
                    String.valueOf(row.getAssigned()),
                    String.valueOf(row.getResolved()),
                    String.valueOf(row.getTransferredAway()),
                    seconds(row.getMedianFirstResponseSeconds()),
                    String.valueOf(row.getFirstResponseSampleSize())));
        }
        return csv.toBytes();
    }

    public static byte[] volume(ReportVolumeResponse volume) {
        TreeSet<String> channels = new TreeSet<>();
        for (ReportVolumeDay day : volume.getDays()) {
            channels.addAll(day.getNewByChannel().keySet());
            channels.addAll(day.getResolvedByChannel().keySet());
        }

        List<String> header = new ArrayList<>(List.of("date", "new_conversations", "resolved_conversations"));
        for (String channel : channels) {
            header.add("new_" + channel);
        }
        for (String channel : channels) {
            header.add("resolved_" + channel);
        }

        CsvRows csv = new CsvRows();
        csv.line(header);
        for (ReportVolumeDay day : volume.getDays()) {
            List<String> cells = new ArrayList<>(List.of(
                    day.getDate().toString(),
                    String.valueOf(day.getNewConversations()),
                    String.valueOf(day.getResolvedConversations())));
            for (String channel : channels) {
                cells.add(String.valueOf(day.getNewByChannel().getOrDefault(channel, 0L)));
            }
            for (String channel : channels) {
                cells.add(String.valueOf(day.getResolvedByChannel().getOrDefault(channel, 0L)));
            }
            csv.line(cells);
        }
        return csv.toBytes();
    }

    public static byte[] outbound(List<OutboundReportCampaign> campaigns, ZoneId zone) {
        CsvRows csv = new CsvRows();
        csv.line(List.of("campaign_id", "name", "channel", "status", "started_at", "finished_at", "reply_inbox",
                "recipients", "sent", "unconfirmed", "failed", "skipped", "not_sent", "replied", "reply_rate",
                "median_reply_seconds", "unsubscribed", "unsubscribe_rate"));
        for (OutboundReportCampaign row : campaigns) {
            csv.line(List.of(
                    text(row.getId()),
                    text(row.getName()),
                    text(row.getChannel()),
                    text(row.getStatus()),
                    dateTime(row.getStartedAt(), zone),
                    dateTime(row.getFinishedAt(), zone),
                    text(row.getReplyInboxName()),
                    String.valueOf(row.getRecipients()),
                    String.valueOf(row.getSent()),
                    String.valueOf(row.getDispatched()),
                    String.valueOf(row.getFailed()),
                    String.valueOf(row.getSkipped()),
                    String.valueOf(row.getPending()),
                    String.valueOf(row.getReplied()),
                    rate(row.getReplyRate()),
                    seconds(row.getMedianReplySeconds()),
                    String.valueOf(row.getUnsubscribed()),
                    rate(row.getUnsubscribeRate())));
        }
        return csv.toBytes();
    }

    static String text(String value) {
        return CsvRows.text(value);
    }

    private static String seconds(Double value) {
        return value == null ? "" : String.valueOf(Math.round(value));
    }

    private static String rate(Double value) {
        return value == null ? "" : String.format(Locale.ROOT, "%.4f", value);
    }

    private static String dateTime(Instant value, ZoneId zone) {
        return value == null ? "" : DATE_TIME.format(value.atZone(zone));
    }
}
