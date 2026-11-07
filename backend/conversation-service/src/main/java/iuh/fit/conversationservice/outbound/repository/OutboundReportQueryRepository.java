package iuh.fit.conversationservice.outbound.repository;

import iuh.fit.conversationservice.service.report.ReportFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class OutboundReportQueryRepository {

    private static final String CAMPAIGN_FILTER = """
            WHERE c.tenant_id = :tenantId
            AND c.started_at IS NOT NULL
            AND c.started_at >= :fromUtc AND c.started_at < :toUtc
            AND (CAST(:channelType AS VARCHAR) IS NULL OR c.channel = :channelType)
            AND (CAST(:inboxId AS VARCHAR) IS NULL OR c.reply_inbox_id = :inboxId)
            """;

    private static final String RECIPIENT_COUNTS = """
            COUNT(r.id) AS recipients,
            COUNT(r.id) FILTER (WHERE r.status = 'SENT') AS sent,
            COUNT(r.id) FILTER (WHERE r.status = 'DISPATCHED') AS dispatched,
            COUNT(r.id) FILTER (WHERE r.status = 'FAILED') AS failed,
            COUNT(r.id) FILTER (WHERE r.status = 'SKIPPED') AS skipped,
            COUNT(r.id) FILTER (WHERE r.status = 'PENDING') AS pending,
            COUNT(r.replied_at) AS replied,
            COUNT(r.unsubscribed_at) AS unsubscribed,
            percentile_cont(0.5) WITHIN GROUP (
                ORDER BY GREATEST(0, EXTRACT(EPOCH FROM (r.replied_at - COALESCE(r.sent_at, r.dispatched_at)))))
                FILTER (WHERE r.replied_at IS NOT NULL AND COALESCE(r.sent_at, r.dispatched_at) IS NOT NULL)
                AS median_reply_seconds
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public List<CampaignRow> campaignRows(ReportFilter filter, int limit) {
        String sql = """
                SELECT c.id, c.name, c.channel, c.status, c.started_at, c.finished_at,
                       c.reply_inbox_id, i.name AS reply_inbox_name,
                """ + RECIPIENT_COUNTS + """
                FROM outbound_campaigns c
                LEFT JOIN outbound_campaign_recipients r ON r.campaign_id = c.id
                LEFT JOIN team_inboxes i ON i.id = c.reply_inbox_id
                """ + CAMPAIGN_FILTER + """
                GROUP BY c.id, i.name
                ORDER BY c.started_at DESC, c.id
                LIMIT :limit
                """;
        MapSqlParameterSource params = params(filter).addValue("limit", limit, Types.INTEGER);
        return jdbc.query(sql, params, (rs, i) -> new CampaignRow(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("channel"),
                rs.getString("status"),
                instant(rs, "started_at"),
                instant(rs, "finished_at"),
                rs.getString("reply_inbox_id"),
                rs.getString("reply_inbox_name"),
                counts(rs)));
    }

    public List<ChannelTotals> totalsByChannel(ReportFilter filter) {
        String sql = """
                SELECT c.channel, GROUPING(c.channel) AS is_total, COUNT(DISTINCT c.id) AS campaigns,
                """ + RECIPIENT_COUNTS + """
                FROM outbound_campaigns c
                LEFT JOIN outbound_campaign_recipients r ON r.campaign_id = c.id
                """ + CAMPAIGN_FILTER + """
                GROUP BY GROUPING SETS ((c.channel), ())
                """;
        return jdbc.query(sql, params(filter), (rs, i) -> new ChannelTotals(
                rs.getInt("is_total") == 1 ? null : rs.getString("channel"),
                rs.getLong("campaigns"),
                counts(rs)));
    }

    public Map<String, Long> skipReasons(ReportFilter filter) {
        String sql = """
                SELECT r.skip_reason, COUNT(*) AS total
                FROM outbound_campaigns c
                JOIN outbound_campaign_recipients r ON r.campaign_id = c.id
                """ + CAMPAIGN_FILTER + """
                AND r.status = 'SKIPPED' AND r.skip_reason IS NOT NULL
                GROUP BY r.skip_reason
                ORDER BY total DESC
                """;
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query(sql, params(filter), rs -> {
            result.put(rs.getString("skip_reason"), rs.getLong("total"));
        });
        return result;
    }

    private static RecipientCounts counts(ResultSet rs) throws SQLException {
        double median = rs.getDouble("median_reply_seconds");
        Double medianReplySeconds = rs.wasNull() ? null : median;
        return new RecipientCounts(
                rs.getLong("recipients"),
                rs.getLong("sent"),
                rs.getLong("dispatched"),
                rs.getLong("failed"),
                rs.getLong("skipped"),
                rs.getLong("pending"),
                rs.getLong("replied"),
                rs.getLong("unsubscribed"),
                medianReplySeconds);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value != null ? value.toInstant() : null;
    }

    private static MapSqlParameterSource params(ReportFilter filter) {
        return new MapSqlParameterSource()
                .addValue("tenantId", filter.tenantId(), Types.VARCHAR)
                .addValue("inboxId", filter.inboxId(), Types.VARCHAR)
                .addValue("channelType", filter.channelType(), Types.VARCHAR)
                .addValue("fromUtc", filter.fromUtc().atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)
                .addValue("toUtc", filter.toUtc().atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE);
    }

    public record RecipientCounts(long recipients, long sent, long dispatched, long failed, long skipped,
            long pending, long replied, long unsubscribed, Double medianReplySeconds) {

        public long reached() {
            return sent + dispatched;
        }
    }

    public record CampaignRow(String id, String name, String channel, String status, Instant startedAt,
            Instant finishedAt, String replyInboxId, String replyInboxName, RecipientCounts counts) {
    }

    public record ChannelTotals(String channel, long campaigns, RecipientCounts counts) {
    }
}
