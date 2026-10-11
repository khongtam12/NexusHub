package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.dto.response.report.ReportDurationStat;
import iuh.fit.conversationservice.service.report.ReportFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class ReportQueryRepository {

    private static final String CONVERSATION_FILTER = """
            c.tenant_id = :tenantId
            AND COALESCE(c.is_spam, FALSE) = FALSE
            AND (CAST(:inboxId AS VARCHAR) IS NULL OR c.inbox_id = :inboxId)
            AND (CAST(:channelType AS VARCHAR) IS NULL OR c.channel_type = :channelType)
            """;

    private static final String COHORT = """
            FROM conversation_metrics m
            JOIN conversations c ON c.id = m.conversation_id
            WHERE %s
            AND (CAST(:agentId AS VARCHAR) IS NULL OR c.assigned_agent_id = :agentId)
            AND m.created_at >= :fromUtc AND m.created_at < :toUtc
            """.formatted(CONVERSATION_FILTER);

    private static final String RESOLUTIONS = """
            FROM conversation_state_transitions t
            JOIN conversations c ON c.id = t.conversation_id
            WHERE %s
            AND (CAST(:agentId AS VARCHAR) IS NULL OR t.assignee_id = :agentId)
            AND t.to_status = 'RESOLVED'
            AND (t.from_status IS NULL OR t.from_status <> 'RESOLVED')
            AND t.timestamp >= :fromUtc AND t.timestamp < :toUtc
            """.formatted(CONVERSATION_FILTER);

    private static final String LOCAL_DATE = "CAST((%s AT TIME ZONE 'UTC') AT TIME ZONE :tz AS DATE)";

    private static final String DURATION_STAT = """
            percentile_cont(0.5) WITHIN GROUP (ORDER BY %1$s) FILTER (WHERE %2$s) AS %3$s_median,
            percentile_cont(0.9) WITHIN GROUP (ORDER BY %1$s) FILTER (WHERE %2$s) AS %3$s_p90,
            COUNT(*) FILTER (WHERE %2$s) AS %3$s_count
            """;

    private static final String WAIT_SECONDS =
            "GREATEST(0, EXTRACT(EPOCH FROM (m.first_assigned_at - m.first_handoff_at)))";
    private static final String WAIT_PRESENT =
            "m.first_assigned_at IS NOT NULL AND m.first_handoff_at IS NOT NULL";
    private static final String REPLY_SECONDS =
            "GREATEST(0, EXTRACT(EPOCH FROM (m.first_agent_reply_at - m.first_handoff_at)))";
    private static final String REPLY_PRESENT =
            "m.first_agent_reply_at IS NOT NULL AND m.first_handoff_at IS NOT NULL";
    private static final String RESOLUTION_SECONDS =
            "GREATEST(0, EXTRACT(EPOCH FROM (m.first_resolved_at - m.created_at)))";
    private static final String RESOLUTION_PRESENT = "m.first_resolved_at IS NOT NULL";

    private final NamedParameterJdbcTemplate jdbc;

    public record DailyChannelCount(LocalDate date, String channelType, long count) {
    }

    public record AutomationCounts(long total, long handedOff, long botResolved) {
    }

    public record ResponseTimeStats(ReportDurationStat waitForAssignment, ReportDurationStat firstResponse,
            ReportDurationStat resolution, long resolved, long reopened) {
    }

    public record AgentActivity(String agentId, long assigned, long resolved, long transferredAway) {
    }

    public record AgentFirstResponse(String agentId, Double medianSeconds, long sampleSize) {
    }

    public record HourCount(int isoDayOfWeek, int hour, long count) {
    }

    public long countNew(ReportFilter filter) {
        return count("SELECT COUNT(*) " + COHORT, filter);
    }

    public long countResolved(ReportFilter filter) {
        return count("SELECT COUNT(*) " + RESOLUTIONS, filter);
    }

    public Map<String, Long> openByStatus(ReportFilter filter) {
        String sql = """
                SELECT c.status, COUNT(*) AS total
                FROM conversations c
                WHERE %s
                AND (CAST(:agentId AS VARCHAR) IS NULL OR c.assigned_agent_id = :agentId)
                AND c.status <> 'RESOLVED'
                GROUP BY c.status
                """.formatted(CONVERSATION_FILTER);
        return countsByKey(sql, filter);
    }

    public List<DailyChannelCount> newByDayAndChannel(ReportFilter filter) {
        String day = LOCAL_DATE.formatted("m.created_at");
        String sql = "SELECT " + day + " AS day, c.channel_type, COUNT(*) AS total " + COHORT
                + " GROUP BY 1, 2";
        return jdbc.query(sql, params(filter), this::dailyChannelCount);
    }

    public List<DailyChannelCount> resolvedByDayAndChannel(ReportFilter filter) {
        String day = LOCAL_DATE.formatted("t.timestamp");
        String sql = "SELECT " + day + " AS day, c.channel_type, COUNT(*) AS total " + RESOLUTIONS
                + " GROUP BY 1, 2";
        return jdbc.query(sql, params(filter), this::dailyChannelCount);
    }

    public AutomationCounts automation(ReportFilter filter) {
        String sql = """
                SELECT COUNT(*) AS total,
                       COUNT(m.first_handoff_at) AS handed_off,
                       COUNT(*) FILTER (WHERE m.first_resolved_at IS NOT NULL AND m.first_handoff_at IS NULL)
                           AS bot_resolved
                """ + COHORT;
        return jdbc.queryForObject(sql, params(filter), (rs, i) -> new AutomationCounts(
                rs.getLong("total"), rs.getLong("handed_off"), rs.getLong("bot_resolved")));
    }

    public Map<String, Long> handoffReasons(ReportFilter filter) {
        String sql = "SELECT m.first_handoff_trigger, COUNT(*) AS total " + COHORT
                + " AND m.first_handoff_at IS NOT NULL GROUP BY m.first_handoff_trigger";
        return countsByKey(sql, filter);
    }

    public ResponseTimeStats responseTimes(ReportFilter filter) {
        String sql = "SELECT "
                + DURATION_STAT.formatted(WAIT_SECONDS, WAIT_PRESENT, "wait") + ", "
                + DURATION_STAT.formatted(REPLY_SECONDS, REPLY_PRESENT, "reply") + ", "
                + DURATION_STAT.formatted(RESOLUTION_SECONDS, RESOLUTION_PRESENT, "resolution") + ", "
                + "COUNT(*) FILTER (WHERE m.first_resolved_at IS NOT NULL AND m.reopen_count > 0) AS reopened "
                + COHORT;
        return jdbc.queryForObject(sql, params(filter), (rs, i) -> new ResponseTimeStats(
                durationStat(rs, "wait"),
                durationStat(rs, "reply"),
                durationStat(rs, "resolution"),
                rs.getLong("resolution_count"),
                rs.getLong("reopened")));
    }

    public List<AgentActivity> agentActivity(ReportFilter filter) {
        String sql = """
                WITH tr AS (
                    SELECT t.assignee_id, t.from_status, t.to_status, t.timestamp,
                           LAG(t.assignee_id) OVER (PARTITION BY t.conversation_id ORDER BY t.timestamp, t.id)
                               AS previous_assignee
                    FROM conversation_state_transitions t
                    JOIN conversations c ON c.id = t.conversation_id
                    WHERE %s
                    AND t.timestamp < :toUtc
                ),
                events AS (
                    SELECT assignee_id AS agent_id,
                           CASE WHEN assignee_id IS DISTINCT FROM previous_assignee THEN 1 ELSE 0 END AS assigned,
                           CASE WHEN to_status = 'RESOLVED'
                                     AND (from_status IS NULL OR from_status <> 'RESOLVED') THEN 1 ELSE 0 END
                               AS resolved,
                           0 AS transferred_away
                    FROM tr
                    WHERE timestamp >= :fromUtc AND assignee_id IS NOT NULL
                    UNION ALL
                    SELECT previous_assignee, 0, 0, 1
                    FROM tr
                    WHERE timestamp >= :fromUtc
                    AND previous_assignee IS NOT NULL AND assignee_id IS NOT NULL
                    AND assignee_id <> previous_assignee
                )
                SELECT agent_id, SUM(assigned) AS assigned, SUM(resolved) AS resolved,
                       SUM(transferred_away) AS transferred_away
                FROM events
                WHERE CAST(:agentId AS VARCHAR) IS NULL OR agent_id = :agentId
                GROUP BY agent_id
                """.formatted(CONVERSATION_FILTER);
        return jdbc.query(sql, params(filter), (rs, i) -> new AgentActivity(
                rs.getString("agent_id"), rs.getLong("assigned"), rs.getLong("resolved"),
                rs.getLong("transferred_away")));
    }

    public List<AgentFirstResponse> agentFirstResponse(ReportFilter filter) {
        String sql = """
                SELECT m.first_agent_reply_by AS agent_id,
                       percentile_cont(0.5) WITHIN GROUP (ORDER BY %s) AS median_seconds,
                       COUNT(*) AS samples
                FROM conversation_metrics m
                JOIN conversations c ON c.id = m.conversation_id
                WHERE %s
                AND m.first_agent_reply_by IS NOT NULL
                AND (CAST(:agentId AS VARCHAR) IS NULL OR m.first_agent_reply_by = :agentId)
                AND %s
                AND m.first_agent_reply_at >= :fromUtc AND m.first_agent_reply_at < :toUtc
                GROUP BY m.first_agent_reply_by
                """.formatted(REPLY_SECONDS, CONVERSATION_FILTER, REPLY_PRESENT);
        return jdbc.query(sql, params(filter), (rs, i) -> new AgentFirstResponse(
                rs.getString("agent_id"), nullableDouble(rs, "median_seconds"), rs.getLong("samples")));
    }

    public List<HourCount> busyHours(ReportFilter filter) {
        String local = "((m.created_at AT TIME ZONE 'UTC') AT TIME ZONE :tz)";
        String sql = "SELECT CAST(EXTRACT(ISODOW FROM " + local + ") AS INTEGER) AS dow, "
                + "CAST(EXTRACT(HOUR FROM " + local + ") AS INTEGER) AS hour, COUNT(*) AS total "
                + COHORT + " GROUP BY 1, 2";
        return jdbc.query(sql, params(filter), (rs, i) -> new HourCount(
                rs.getInt("dow"), rs.getInt("hour"), rs.getLong("total")));
    }

    private long count(String sql, ReportFilter filter) {
        Long total = jdbc.queryForObject(sql, params(filter), Long.class);
        return total != null ? total : 0L;
    }

    private Map<String, Long> countsByKey(String sql, ReportFilter filter) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.query(sql, params(filter), rs -> {
            result.put(rs.getString(1), rs.getLong("total"));
        });
        return result;
    }

    private DailyChannelCount dailyChannelCount(ResultSet rs, int rowNum) throws SQLException {
        return new DailyChannelCount(rs.getObject("day", LocalDate.class), rs.getString("channel_type"),
                rs.getLong("total"));
    }

    private static ReportDurationStat durationStat(ResultSet rs, String prefix) throws SQLException {
        return ReportDurationStat.builder()
                .medianSeconds(nullableDouble(rs, prefix + "_median"))
                .p90Seconds(nullableDouble(rs, prefix + "_p90"))
                .sampleSize(rs.getLong(prefix + "_count"))
                .build();
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }

    private static MapSqlParameterSource params(ReportFilter filter) {
        return new MapSqlParameterSource()
                .addValue("tenantId", filter.tenantId(), Types.VARCHAR)
                .addValue("inboxId", filter.inboxId(), Types.VARCHAR)
                .addValue("channelType", filter.channelType(), Types.VARCHAR)
                .addValue("agentId", filter.agentId(), Types.VARCHAR)
                .addValue("tz", filter.zone().getId(), Types.VARCHAR)
                .addValue("fromUtc", filter.fromUtc())
                .addValue("toUtc", filter.toUtc());
    }
}
