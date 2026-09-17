package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.TeamInbox;
import lombok.extern.slf4j.Slf4j;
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

    public boolean isOutsideOfficeHours(TeamInbox inbox, Instant receivedAt) {
        if (inbox == null) {
            return false;
        }

        if (!inbox.isOfficeHoursEnabled()) {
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

        System.out.println("receivedAt:"+receivedAt);
        ZonedDateTime currentTime = receivedAt != null
                ? receivedAt.atZone(zoneId)
                : ZonedDateTime.now(zoneId);

        String currentDay = currentTime.getDayOfWeek().name().substring(0, 3);
        System.out.println("currentDay:"+currentDay);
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

    private Set<String> parseWorkingDays(String workingDays) {
        return Arrays.stream(workingDays.split(","))
                .map(String::trim)
                .filter(day -> !day.isBlank())
                .map(String::toUpperCase)
                .collect(Collectors.toSet());
    }

    private ZoneId parseZoneId(String timezone, String inboxId) {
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

    private LocalTime parseTime(String value) {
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
