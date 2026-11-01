package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeDay;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public final class ReportCsvWriter {

    private static final String BOM = "﻿";
    private static final String LINE_END = "\r\n";

    private ReportCsvWriter() {
    }

    public static byte[] agents(List<ReportAgentPerformance> rows) {
        StringBuilder csv = new StringBuilder(BOM);
        line(csv, List.of("agent_id", "name", "email", "assigned", "resolved", "transferred_away",
                "median_first_response_seconds", "first_response_sample_size"));
        for (ReportAgentPerformance row : rows) {
            line(csv, List.of(
                    text(row.getAgentId()),
                    text(row.getName()),
                    text(row.getEmail()),
                    String.valueOf(row.getAssigned()),
                    String.valueOf(row.getResolved()),
                    String.valueOf(row.getTransferredAway()),
                    seconds(row.getMedianFirstResponseSeconds()),
                    String.valueOf(row.getFirstResponseSampleSize())));
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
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

        StringBuilder csv = new StringBuilder(BOM);
        line(csv, header);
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
            line(csv, cells);
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String text(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    private static String seconds(Double value) {
        return value == null ? "" : String.valueOf(Math.round(value));
    }

    private static void line(StringBuilder csv, List<String> cells) {
        csv.append(String.join(",", cells)).append(LINE_END);
    }
}
