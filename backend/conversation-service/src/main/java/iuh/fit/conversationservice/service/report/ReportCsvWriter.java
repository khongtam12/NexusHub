package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeDay;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import iuh.fit.conversationservice.util.CsvRows;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public final class ReportCsvWriter {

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

    static String text(String value) {
        return CsvRows.text(value);
    }

    private static String seconds(Double value) {
        return value == null ? "" : String.valueOf(Math.round(value));
    }
}
