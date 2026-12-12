package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.TeamInbox;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
public class OfficeHoursEvaluator {

    private static final DateTimeFormatter TIME_12H_FORMATTER = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);

    private static final DateTimeFormatter TIME_24H_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");

    private static final Set<String> VALID_DAYS = Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

    private final PlanEntitlementGuard planEntitlementGuard;

    public OfficeHoursEvaluator() {
        this(null);
    }

    @Autowired
    public OfficeHoursEvaluator(PlanEntitlementGuard planEntitlementGuard) {
        this.planEntitlementGuard = planEntitlementGuard;
    }

    public boolean isOutsideOfficeHours(TeamInbox inbox, Instant receivedAt) {
        if (inbox == null) {
            return false;
        }

        if (!inbox.isOfficeHoursEnabled()) {
            return false;
        }

        if (planEntitlementGuard != null
                && inbox.getTenantId() != null
                && !planEntitlementGuard.hasFeature(inbox.getTenantId(), "OFFICE_HOURS")) {
            return false;
        }

        if (isBlank(inbox.getWorkingDays())
                || isBlank(inbox.getStartTime())
                || isBlank(inbox.getEndTime())) {
            log.info(
                    "[OfficeHours] Missing office hours config inboxId={}",
                    inbox.getId()
            );
            return false;
        }

        ZoneId zoneId = parseZoneId(inbox.getTimezone(), inbox.getId());

        ZonedDateTime currentTime = receivedAt != null
                ? receivedAt.atZone(zoneId)
                : ZonedDateTime.now(zoneId);

        String currentDay = currentTime.getDayOfWeek().name().substring(0, 3);
        Set<String> workingDays = parseWorkingDays(inbox.getWorkingDays());

        if (!workingDays.contains(currentDay)) {
            return true;
        }

        LocalTime startTime = parseTime(inbox.getStartTime());
        LocalTime endTime = parseTime(inbox.getEndTime());

        if (startTime == null || endTime == null) {
            log.info(
                    "[OfficeHours] Invalid office hours time inboxId={} start={} end={}",
                    inbox.getId(),
                    inbox.getStartTime(),
                    inbox.getEndTime()
            );
            return false;
        }

        LocalTime now = currentTime.toLocalTime();

        if (startTime.equals(endTime)) {
            return false;
        }

        if (startTime.isBefore(endTime)) {
            return now.isBefore(startTime) || !now.isBefore(endTime);
        }

        return now.isBefore(startTime) && !now.isBefore(endTime);
    }

    public boolean isValidSchedule(String workingDays, String startTime, String endTime, String timezone) {
        if (isBlank(workingDays) || isBlank(timezone)) {
            return false;
        }

        Set<String> days = parseWorkingDays(workingDays);
        if (days.isEmpty() || !VALID_DAYS.containsAll(days)) {
            return false;
        }

        LocalTime start = parseTime(startTime);
        LocalTime end = parseTime(endTime);
        if (start == null || end == null || start.equals(end)) {
            return false;
        }

        try {
            ZoneId.of(timezone);
            return true;
        } catch (DateTimeException ex) {
            return false;
        }
    }

    // package-private: dùng chung với BusinessHoursCalculator
    Set<String> parseWorkingDays(String workingDays) {
        return Arrays.stream(workingDays.split(","))
                .map(String::trim)
                .filter(day -> !day.isBlank())
                .map(String::toUpperCase)
                .collect(Collectors.toSet());
    }

    ZoneId parseZoneId(String timezone, String inboxId) {
        try {
            if (!isBlank(timezone)) {
                return ZoneId.of(timezone);
            }
        } catch (Exception ex) {
            log.warn(
                    "[OfficeHours] Invalid timezone inboxId={} timezone={}",
                    inboxId,
                    timezone
            );
        }

        return ZoneId.of("UTC");
    }

    LocalTime parseTime(String value) {
        if (isBlank(value)) {
            return null;
        }

        try {
            return LocalTime.parse(value.trim().toUpperCase(), TIME_12H_FORMATTER);
        } catch (Exception ignored) {
        }

        try {
            return LocalTime.parse(value.trim(), TIME_24H_FORMATTER);
        } catch (Exception ignored) {
        }

        return null;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
