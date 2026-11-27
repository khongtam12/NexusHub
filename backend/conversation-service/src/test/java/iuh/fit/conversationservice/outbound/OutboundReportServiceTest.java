package iuh.fit.conversationservice.outbound;

import iuh.fit.conversationservice.dto.response.report.OutboundReportResponse;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.CampaignRow;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.ChannelTotals;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.RecipientCounts;
import iuh.fit.conversationservice.outbound.service.OutboundReportService;
import iuh.fit.conversationservice.service.report.ReportFilter;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OutboundReportServiceTest {

    private static final ReportFilter FILTER = ReportFilter.of("t1", "2026-11-01", "2026-11-07",
            "Asia/Ho_Chi_Minh", null, null, null);

    private final OutboundReportQueryRepository repository = mock(OutboundReportQueryRepository.class);

    private static RecipientCounts counts(long sent, long dispatched, long replied, long unsubscribed) {
        return new RecipientCounts(sent + dispatched + 1, sent, dispatched, 1, 0, 0, replied, unsubscribed, 120.0);
    }

    private static CampaignRow row(String id, String channel, RecipientCounts counts) {
        return new CampaignRow(id, "Campaign " + id, channel, "SENT", Instant.parse("2026-11-05T03:00:00Z"),
                null, null, null, counts);
    }

    @Test
    void ratesUseReachedRecipientsAndUnsubscribeIsEmailOnly() {
        RecipientCounts email = counts(6, 2, 2, 1);
        RecipientCounts telegram = counts(4, 0, 1, 0);
        when(repository.campaignRows(eq(FILTER), eq(501))).thenReturn(List.of(
                row("e", "EMAIL", email), row("t", "TELEGRAM", telegram)));
        when(repository.totalsByChannel(FILTER)).thenReturn(List.of(
                new ChannelTotals("EMAIL", 1, email),
                new ChannelTotals("TELEGRAM", 1, telegram),
                new ChannelTotals(null, 2, counts(10, 2, 3, 1))));
        when(repository.skipReasons(FILTER)).thenReturn(Map.of("NO_EMAIL", 4L));

        OutboundReportResponse report = new OutboundReportService(repository, 500).report(FILTER);

        assertThat(report.getSummary().getCampaigns()).isEqualTo(2);
        assertThat(report.getSummary().getReplyRate()).isEqualTo(0.25);
        assertThat(report.getSummary().getUnsubscribeRate()).isEqualTo(0.125);
        assertThat(report.getByChannel().get("EMAIL").getUnsubscribeRate()).isEqualTo(0.125);
        assertThat(report.getByChannel().get("TELEGRAM").getUnsubscribeRate()).isNull();
        assertThat(report.getByChannel().get("TELEGRAM").getReplyRate()).isEqualTo(0.25);
        assertThat(report.getCampaigns()).extracting("unsubscribeRate").containsExactly(0.125, null);
        assertThat(report.getSkipReasons()).containsEntry("NO_EMAIL", 4L);
        assertThat(report.getTimezone()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(report.isTruncated()).isFalse();
    }

    @Test
    void emptyPeriodHasZeroTotalsAndNullRates() {
        when(repository.campaignRows(any(), eq(501))).thenReturn(List.of());
        when(repository.totalsByChannel(FILTER)).thenReturn(List.of());
        when(repository.skipReasons(FILTER)).thenReturn(Map.of());

        OutboundReportResponse report = new OutboundReportService(repository, 500).report(FILTER);

        assertThat(report.getSummary().getRecipients()).isZero();
        assertThat(report.getSummary().getReplyRate()).isNull();
        assertThat(report.getSummary().getUnsubscribeRate()).isNull();
        assertThat(report.getByChannel()).containsOnlyKeys("EMAIL", "TELEGRAM");
        assertThat(report.getCampaigns()).isEmpty();
    }

    @Test
    void extraRowMarksListAsTruncated() {
        RecipientCounts c = counts(1, 0, 0, 0);
        when(repository.campaignRows(any(), eq(3))).thenReturn(List.of(
                row("a", "EMAIL", c), row("b", "EMAIL", c), row("c", "EMAIL", c)));
        when(repository.totalsByChannel(FILTER)).thenReturn(List.of());
        when(repository.skipReasons(FILTER)).thenReturn(Map.of());

        OutboundReportResponse report = new OutboundReportService(repository, 2).report(FILTER);

        assertThat(report.isTruncated()).isTrue();
        assertThat(report.getCampaigns()).extracting("id").containsExactly("a", "b");
    }
}
