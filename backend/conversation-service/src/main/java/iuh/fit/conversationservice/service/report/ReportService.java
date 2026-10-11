package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.response.TeammateClientResponse;
import iuh.fit.conversationservice.dto.response.report.ReportAgentPerformance;
import iuh.fit.conversationservice.dto.response.report.ReportAutomationResponse;
import iuh.fit.conversationservice.dto.response.report.ReportBusyHoursResponse;
import iuh.fit.conversationservice.dto.response.report.ReportOverviewResponse;
import iuh.fit.conversationservice.dto.response.report.ReportResponseTimesResponse;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeDay;
import iuh.fit.conversationservice.dto.response.report.ReportVolumeResponse;
import iuh.fit.conversationservice.repository.ReportQueryRepository;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AgentActivity;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AgentFirstResponse;
import iuh.fit.conversationservice.repository.ReportQueryRepository.AutomationCounts;
import iuh.fit.conversationservice.repository.ReportQueryRepository.DailyChannelCount;
import iuh.fit.conversationservice.repository.ReportQueryRepository.HourCount;
import iuh.fit.conversationservice.repository.ReportQueryRepository.ResponseTimeStats;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final String AUTOMATED_SENDER_PREFIX = "system:";

    private final ReportQueryRepository reportQueryRepository;
    private final MembershipClient membershipClient;

    public ReportOverviewResponse overview(ReportFilter filter) {
        ReportFilter previous = filter.previousPeriod();
        return ReportOverviewResponse.builder()
                .from(filter.fromDate())
                .to(filter.toDate())
                .timezone(filter.zone().getId())
                .newConversations(reportQueryRepository.countNew(filter))
                .resolvedConversations(reportQueryRepository.countResolved(filter))
                .previousNewConversations(reportQueryRepository.countNew(previous))
                .previousResolvedConversations(reportQueryRepository.countResolved(previous))
                .openByStatus(reportQueryRepository.openByStatus(filter))
                .build();
    }

    public ReportVolumeResponse volume(ReportFilter filter) {
        Map<LocalDate, Map<String, Long>> created = byDay(reportQueryRepository.newByDayAndChannel(filter));
        Map<LocalDate, Map<String, Long>> resolved = byDay(reportQueryRepository.resolvedByDayAndChannel(filter));

        List<ReportVolumeDay> days = new ArrayList<>();
        for (LocalDate day = filter.fromDate(); !day.isAfter(filter.toDate()); day = day.plusDays(1)) {
            Map<String, Long> newByChannel = created.getOrDefault(day, Map.of());
            Map<String, Long> resolvedByChannel = resolved.getOrDefault(day, Map.of());
            days.add(ReportVolumeDay.builder()
                    .date(day)
                    .newConversations(sum(newByChannel))
                    .resolvedConversations(sum(resolvedByChannel))
                    .newByChannel(newByChannel)
                    .resolvedByChannel(resolvedByChannel)
                    .build());
        }
        return ReportVolumeResponse.builder()
                .timezone(filter.zone().getId())
                .days(days)
                .build();
    }

    public ReportAutomationResponse automation(ReportFilter filter) {
        AutomationCounts counts = reportQueryRepository.automation(filter);
        return ReportAutomationResponse.builder()
                .newConversations(counts.total())
                .handedOff(counts.handedOff())
                .botResolved(counts.botResolved())
                .handoffRate(rate(counts.handedOff(), counts.total()))
                .botResolutionRate(rate(counts.botResolved(), counts.total()))
                .handoffReasons(reportQueryRepository.handoffReasons(filter))
                .build();
    }

    public ReportResponseTimesResponse responseTimes(ReportFilter filter) {
        ResponseTimeStats stats = reportQueryRepository.responseTimes(filter);
        return ReportResponseTimesResponse.builder()
                .waitForAssignment(stats.waitForAssignment())
                .firstResponse(stats.firstResponse())
                .resolution(stats.resolution())
                .resolvedConversations(stats.resolved())
                .reopenedConversations(stats.reopened())
                .reopenRate(rate(stats.reopened(), stats.resolved()))
                .build();
    }

    public List<ReportAgentPerformance> agents(ReportFilter filter) {
        Map<String, ReportAgentPerformance> rows = new HashMap<>();
        for (AgentActivity activity : reportQueryRepository.agentActivity(filter)) {
            if (isAutomated(activity.agentId())) {
                continue;
            }
            rows.put(activity.agentId(), row(activity.agentId()).toBuilder()
                    .assigned(activity.assigned())
                    .resolved(activity.resolved())
                    .transferredAway(activity.transferredAway())
                    .build());
        }
        for (AgentFirstResponse response : reportQueryRepository.agentFirstResponse(filter)) {
            if (isAutomated(response.agentId())) {
                continue;
            }
            ReportAgentPerformance current = rows.getOrDefault(response.agentId(), row(response.agentId()));
            rows.put(response.agentId(), current.toBuilder()
                    .medianFirstResponseSeconds(response.medianSeconds())
                    .firstResponseSampleSize(response.sampleSize())
                    .build());
        }

        Map<String, TeammateClientResponse> teammates = rows.isEmpty() ? Map.of() : teammates(filter.tenantId());
        return rows.values().stream()
                .map(row -> withTeammate(row, teammates.get(row.getAgentId())))
                .sorted(Comparator.comparingLong(ReportAgentPerformance::getResolved).reversed()
                        .thenComparing(ReportAgentPerformance::getAgentId))
                .toList();
    }

    public ReportAgentPerformance agentPerformance(ReportFilter filter) {
        return agents(filter).stream()
                .filter(row -> row.getAgentId().equals(filter.agentId()))
                .findFirst()
                .orElseGet(() -> withTeammate(row(filter.agentId()),
                        teammates(filter.tenantId()).get(filter.agentId())));
    }

    public ReportBusyHoursResponse busyHours(ReportFilter filter) {
        long[][] counts = new long[7][24];
        for (HourCount hourCount : reportQueryRepository.busyHours(filter)) {
            counts[hourCount.isoDayOfWeek() - 1][hourCount.hour()] = hourCount.count();
        }
        return ReportBusyHoursResponse.builder()
                .timezone(filter.zone().getId())
                .newConversationsByWeekdayAndHour(counts)
                .build();
    }

    private static Map<LocalDate, Map<String, Long>> byDay(List<DailyChannelCount> counts) {
        Map<LocalDate, Map<String, Long>> result = new TreeMap<>();
        for (DailyChannelCount count : counts) {
            String channel = count.channelType() != null ? count.channelType() : "UNKNOWN";
            result.computeIfAbsent(count.date(), d -> new LinkedHashMap<>())
                    .merge(channel, count.count(), Long::sum);
        }
        return result;
    }

    private static long sum(Map<String, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    private static Double rate(long part, long total) {
        return total == 0 ? null : (double) part / total;
    }

    private static boolean isAutomated(String agentId) {
        return agentId == null || agentId.startsWith(AUTOMATED_SENDER_PREFIX);
    }

    private static ReportAgentPerformance row(String agentId) {
        return ReportAgentPerformance.builder().agentId(agentId).build();
    }

    private static ReportAgentPerformance withTeammate(ReportAgentPerformance row, TeammateClientResponse teammate) {
        if (teammate == null) {
            return row;
        }
        return row.toBuilder()
                .name(teammate.getName())
                .email(teammate.getEmail())
                .avatarUrl(teammate.getAvatarUrl())
                .build();
    }

    private Map<String, TeammateClientResponse> teammates(String tenantId) {
        Map<String, TeammateClientResponse> result = new HashMap<>();
        try {
            List<TeammateClientResponse> teammates = membershipClient.getTeammatesByTenant(tenantId, null);
            if (teammates != null) {
                for (TeammateClientResponse teammate : teammates) {
                    if (teammate.getUserId() != null) {
                        result.put(teammate.getUserId(), teammate);
                    }
                    if (teammate.getAgentId() != null) {
                        result.put(teammate.getAgentId(), teammate);
                    }
                    if (teammate.getId() != null) {
                        result.put(teammate.getId(), teammate);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Could not fetch teammates for report tenantId={}: {}", tenantId, e.getMessage());
        }
        return result;
    }
}
