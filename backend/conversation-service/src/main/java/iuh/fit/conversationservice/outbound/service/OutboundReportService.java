package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.dto.response.report.OutboundReportCampaign;
import iuh.fit.conversationservice.dto.response.report.OutboundReportResponse;
import iuh.fit.conversationservice.dto.response.report.OutboundReportTotals;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.CampaignRow;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.ChannelTotals;
import iuh.fit.conversationservice.outbound.repository.OutboundReportQueryRepository.RecipientCounts;
import iuh.fit.conversationservice.service.report.ReportFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OutboundReportService {

    private static final String EMAIL = CampaignChannel.EMAIL.name();
    private static final RecipientCounts NO_RECIPIENTS = new RecipientCounts(0, 0, 0, 0, 0, 0, 0, 0, null);

    private final OutboundReportQueryRepository queryRepository;
    private final int maxCampaigns;

    public OutboundReportService(OutboundReportQueryRepository queryRepository,
            @Value("${app.outbound.report.max-campaigns:500}") int maxCampaigns) {
        this.queryRepository = queryRepository;
        this.maxCampaigns = Math.max(1, maxCampaigns);
    }

    public OutboundReportResponse report(ReportFilter filter) {
        List<CampaignRow> rows = queryRepository.campaignRows(filter, maxCampaigns + 1);
        boolean truncated = rows.size() > maxCampaigns;
        List<CampaignRow> shown = truncated ? rows.subList(0, maxCampaigns) : rows;

        ChannelTotals overall = new ChannelTotals(null, 0, NO_RECIPIENTS);
        Map<String, ChannelTotals> channelTotals = new LinkedHashMap<>();
        for (CampaignChannel channel : CampaignChannel.values()) {
            channelTotals.put(channel.name(), new ChannelTotals(channel.name(), 0, NO_RECIPIENTS));
        }
        for (ChannelTotals totals : queryRepository.totalsByChannel(filter)) {
            if (totals.channel() == null) {
                overall = totals;
            } else {
                channelTotals.put(totals.channel(), totals);
            }
        }

        RecipientCounts email = channelTotals.get(EMAIL).counts();
        Map<String, OutboundReportTotals> byChannel = new LinkedHashMap<>();
        channelTotals.forEach((channel, totals) -> byChannel.put(channel,
                totals(totals, EMAIL.equals(channel) ? rate(email.unsubscribed(), email.reached()) : null)));

        return OutboundReportResponse.builder()
                .from(filter.fromDate())
                .to(filter.toDate())
                .timezone(filter.zone().getId())
                .summary(totals(overall, rate(email.unsubscribed(), email.reached())))
                .byChannel(byChannel)
                .skipReasons(queryRepository.skipReasons(filter))
                .campaigns(shown.stream().map(OutboundReportService::campaign).toList())
                .truncated(truncated)
                .build();
    }

    private static OutboundReportTotals totals(ChannelTotals totals, Double unsubscribeRate) {
        RecipientCounts counts = totals.counts();
        return OutboundReportTotals.builder()
                .campaigns(totals.campaigns())
                .recipients(counts.recipients())
                .sent(counts.sent())
                .dispatched(counts.dispatched())
                .failed(counts.failed())
                .skipped(counts.skipped())
                .pending(counts.pending())
                .replied(counts.replied())
                .unsubscribed(counts.unsubscribed())
                .replyRate(rate(counts.replied(), counts.reached()))
                .unsubscribeRate(unsubscribeRate)
                .medianReplySeconds(counts.medianReplySeconds())
                .build();
    }

    private static OutboundReportCampaign campaign(CampaignRow row) {
        RecipientCounts counts = row.counts();
        return OutboundReportCampaign.builder()
                .id(row.id())
                .name(row.name())
                .channel(row.channel())
                .status(row.status())
                .startedAt(row.startedAt())
                .finishedAt(row.finishedAt())
                .replyInboxId(row.replyInboxId())
                .replyInboxName(row.replyInboxName())
                .recipients(counts.recipients())
                .sent(counts.sent())
                .dispatched(counts.dispatched())
                .failed(counts.failed())
                .skipped(counts.skipped())
                .pending(counts.pending())
                .replied(counts.replied())
                .unsubscribed(counts.unsubscribed())
                .replyRate(rate(counts.replied(), counts.reached()))
                .unsubscribeRate(EMAIL.equals(row.channel()) ? rate(counts.unsubscribed(), counts.reached()) : null)
                .medianReplySeconds(counts.medianReplySeconds())
                .build();
    }

    private static Double rate(long part, long whole) {
        return whole > 0 ? (double) part / whole : null;
    }
}
