package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

public record ReportFilter(
        String tenantId,
        LocalDate fromDate,
        LocalDate toDate,
        ZoneId zone,
        String inboxId,
        String channelType,
        String agentId) {

    public static final int MAX_DAYS = 366;
    private static final int DEFAULT_DAYS = 7;

    public static ReportFilter of(String tenantId, String from, String to, String tz,
            String inboxId, String channelType, String agentId) {
        if (isBlank(tenantId)) {
            throw invalid();
        }
        ZoneId zone = parseZone(tz);
        LocalDate toDate = isBlank(to) ? LocalDate.now(zone) : parseDate(to);
        LocalDate fromDate = isBlank(from) ? toDate.minusDays(DEFAULT_DAYS - 1) : parseDate(from);
        if (fromDate.isAfter(toDate) || ChronoUnit.DAYS.between(fromDate, toDate) + 1 > MAX_DAYS) {
            throw invalid();
        }
        return new ReportFilter(tenantId, fromDate, toDate, zone,
                blankToNull(inboxId), blankToNull(channelType), blankToNull(agentId));
    }

    public LocalDateTime fromUtc() {
        return toUtc(fromDate);
    }

    public LocalDateTime toUtc() {
        return toUtc(toDate.plusDays(1));
    }

    public long days() {
        return ChronoUnit.DAYS.between(fromDate, toDate) + 1;
    }

    public ReportFilter previousPeriod() {
        return new ReportFilter(tenantId, fromDate.minusDays(days()), fromDate.minusDays(1), zone,
                inboxId, channelType, agentId);
    }

    public ReportFilter forAgent(String memberId) {
        return new ReportFilter(tenantId, fromDate, toDate, zone, inboxId, channelType, memberId);
    }

    private LocalDateTime toUtc(LocalDate date) {
        return date.atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static ZoneId parseZone(String tz) {
        if (isBlank(tz)) {
            return ZoneId.of("UTC");
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(tz.trim());
        } catch (DateTimeException e) {
            throw invalid();
        }
        if (zone instanceof ZoneOffset) {
            throw invalid();
        }
        return zone;
    }

    private static LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    private static AppException invalid() {
        return new AppException(ErrorCode.INVALID_REPORT_FILTER);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }
}
