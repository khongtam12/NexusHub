package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeDay;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReportCsvWriterTest {

    private static String[] lines(byte[] csv) {
        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿");
        return text.substring(1).split("\r\n");
    }

    @Test
    void agentsHaveHeaderAndRoundedSeconds() {
        byte[] csv = ReportCsvWriter.agents(List.of(ReportAgentPerformance.builder()
                .agentId("member-1").name("Nguyễn An").email("an@example.com")
                .assigned(3).resolved(2).transferredAway(1)
                .medianFirstResponseSeconds(749.6).firstResponseSampleSize(2)
                .build()));

        String[] lines = lines(csv);
        assertThat(lines[0]).isEqualTo("agent_id,name,email,assigned,resolved,transferred_away,"
                + "median_first_response_seconds,first_response_sample_size");
        assertThat(lines[1]).isEqualTo("member-1,Nguyễn An,an@example.com,3,2,1,750,2");
    }

    @Test
    void missingValuesAreEmptyCells() {
        byte[] csv = ReportCsvWriter.agents(List.of(ReportAgentPerformance.builder().agentId("member-2").build()));

        assertThat(lines(csv)[1]).isEqualTo("member-2,,,0,0,0,,0");
    }

    @Test
    void textIsQuotedWhenItContainsSeparatorsQuotesOrNewlines() {
        assertThat(ReportCsvWriter.text("An, Binh")).isEqualTo("\"An, Binh\"");
        assertThat(ReportCsvWriter.text("An \"B\"")).isEqualTo("\"An \"\"B\"\"\"");
        assertThat(ReportCsvWriter.text("line1\nline2")).isEqualTo("\"line1\nline2\"");
        assertThat(ReportCsvWriter.text(null)).isEmpty();
    }

    @Test
    void formulaLikeTextIsNeutralised() {
        assertThat(ReportCsvWriter.text("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(ReportCsvWriter.text("+1")).isEqualTo("'+1");
        assertThat(ReportCsvWriter.text("-2")).isEqualTo("'-2");
        assertThat(ReportCsvWriter.text("@cmd")).isEqualTo("'@cmd");
    }

    @Test
    void volumeHasOneColumnPerChannelPresentInTheRange() {
        ReportVolumeResponse volume = ReportVolumeResponse.builder()
                .timezone("UTC")
                .days(List.of(
                        ReportVolumeDay.builder().date(LocalDate.of(2026, 10, 1))
                                .newConversations(3).resolvedConversations(1)
                                .newByChannel(Map.of("TELEGRAM", 2L, "EMAIL", 1L))
                                .resolvedByChannel(Map.of("TELEGRAM", 1L))
                                .build(),
                        ReportVolumeDay.builder().date(LocalDate.of(2026, 10, 2))
                                .newConversations(0).resolvedConversations(0)
                                .newByChannel(Map.of()).resolvedByChannel(Map.of())
                                .build()))
                .build();

        String[] lines = lines(ReportCsvWriter.volume(volume));

        assertThat(lines).containsExactly(
                "date,new_conversations,resolved_conversations,new_EMAIL,new_TELEGRAM,resolved_EMAIL,resolved_TELEGRAM",
                "2026-10-01,3,1,1,2,0,1",
                "2026-10-02,0,0,0,0,0,0");
    }
}
