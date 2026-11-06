package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.TeamInbox;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.Set;

/**
 * Cộng thời gian làm việc theo office hours của team inbox, dùng để tính hạn SLA.
 *
 * <p>Khung giờ làm việc của mỗi ngày làm việc D (cùng quy ước với {@link OfficeHoursEvaluator}):</p>
 * <ul>
 *   <li>start &lt; end: [D start, D end)</li>
 *   <li>start &gt; end (ca qua đêm): [D start, D+1 end), thuộc về ngày bắt đầu ca</li>
 *   <li>start == end: cả ngày D</li>
 * </ul>
 *
 * <p>Inbox không có, tắt office hours hoặc cấu hình không hợp lệ thì tính 24/7.</p>
 */
@Service
@RequiredArgsConstructor
public class BusinessHoursCalculator {

    /** Giới hạn số ngày tìm khung giờ kế tiếp; quá giới hạn coi như cấu hình hỏng và tính 24/7. */
    static final int MAX_SEARCH_DAYS = 14;

    private final OfficeHoursEvaluator officeHoursEvaluator;

    /**
     * Thời điểm sau {@code minutes} phút làm việc tính từ {@code start}.
     * Nếu {@code start} nằm ngoài giờ làm việc, đồng hồ bắt đầu chạy từ đầu ca kế tiếp.
     */
    public Instant addMinutes(TeamInbox inbox, Instant start, long minutes) {
        if (minutes < 0) {
            throw new IllegalArgumentException("minutes must be >= 0");
        }
        Schedule schedule = scheduleOf(inbox);
        if (schedule == null) {
            return start.plus(Duration.ofMinutes(minutes));
        }

        Duration remaining = Duration.ofMinutes(minutes);
        Instant cursor = start;
        while (true) {
            Window window = schedule.windowAtOrAfter(cursor);
            if (window == null) {
                return cursor.plus(remaining);
            }
            Instant from = cursor.isBefore(window.start()) ? window.start() : cursor;
            Duration available = Duration.between(from, window.end());
            if (remaining.compareTo(available) <= 0) {
                return from.plus(remaining);
            }
            remaining = remaining.minus(available);
            cursor = window.end();
        }
    }

    private Schedule scheduleOf(TeamInbox inbox) {
        if (inbox == null || !inbox.isOfficeHoursEnabled()) {
            return null;
        }
        Set<String> days = inbox.getWorkingDays() == null
                ? Set.of()
                : officeHoursEvaluator.parseWorkingDays(inbox.getWorkingDays());
        LocalTime startTime = officeHoursEvaluator.parseTime(inbox.getStartTime());
        LocalTime endTime = officeHoursEvaluator.parseTime(inbox.getEndTime());
        if (days.isEmpty() || startTime == null || endTime == null) {
            return null;
        }
        ZoneId zone = officeHoursEvaluator.parseZoneId(inbox.getTimezone(), inbox.getId());
        return new Schedule(zone, days, startTime, endTime);
    }

    private record Window(Instant start, Instant end) {
    }

    private record Schedule(ZoneId zone, Set<String> days, LocalTime startTime, LocalTime endTime) {

        /** Khung giờ đang chứa {@code instant}, hoặc khung giờ gần nhất sau nó. */
        Window windowAtOrAfter(Instant instant) {
            // Bắt đầu từ hôm trước để bắt được ca qua đêm của hôm trước còn kéo sang hôm nay.
            LocalDate day = instant.atZone(zone).toLocalDate().minusDays(1);
            for (int i = 0; i <= MAX_SEARCH_DAYS + 1; i++, day = day.plusDays(1)) {
                if (!days.contains(day.getDayOfWeek().name().substring(0, 3))) {
                    continue;
                }
                Window window = windowOf(day);
                if (window.end().isAfter(instant)) {
                    return window;
                }
            }
            return null;
        }

        private Window windowOf(LocalDate day) {
            ZonedDateTime start;
            ZonedDateTime end;
            if (startTime.equals(endTime)) {
                start = day.atStartOfDay(zone);
                end = day.plusDays(1).atStartOfDay(zone);
            } else if (startTime.isBefore(endTime)) {
                start = ZonedDateTime.of(day, startTime, zone);
                end = ZonedDateTime.of(day, endTime, zone);
            } else {
                start = ZonedDateTime.of(day, startTime, zone);
                end = ZonedDateTime.of(day.plusDays(1), endTime, zone);
            }
            return new Window(start.toInstant(), end.toInstant());
        }
    }
}
