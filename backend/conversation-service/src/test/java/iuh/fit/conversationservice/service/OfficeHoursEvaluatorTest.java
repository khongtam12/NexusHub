package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.TeamInbox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class OfficeHoursEvaluatorTest {

    private final OfficeHoursEvaluator evaluator = new OfficeHoursEvaluator();

    private TeamInbox inbox(String days, String start, String end, String timezone) {
        return TeamInbox.builder()
                .officeHoursEnabled(true)
                .workingDays(days)
                .startTime(start)
                .endTime(end)
                .timezone(timezone)
                .build();
    }

    private TeamInbox weekdays() {
        return inbox("MON,TUE,WED,THU,FRI", "08:00 AM", "05:30 PM", "Asia/Ho_Chi_Minh");
    }

    @ParameterizedTest
    @CsvSource({
            "2026-11-02T01:30:00Z, false",
            "2026-11-02T00:59:00Z, true",
            "2026-11-02T01:00:00Z, false",
            "2026-11-02T10:29:00Z, false",
            "2026-11-02T10:30:00Z, true",
            "2026-11-01T03:00:00Z, true"
    })
    void evaluatesWorkingHoursInTheInboxTimezone(String receivedAt, boolean outside) {
        assertThat(evaluator.isOutsideOfficeHours(weekdays(), Instant.parse(receivedAt))).isEqualTo(outside);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-11-02T15:00:00Z, false",
            "2026-11-02T20:00:00Z, false",
            "2026-11-02T08:00:00Z, true"
    })
    void supportsOvernightShifts(String receivedAt, boolean outside) {
        TeamInbox overnight = inbox("MON,TUE", "10:00 PM", "06:00 AM", "Asia/Ho_Chi_Minh");

        assertThat(evaluator.isOutsideOfficeHours(overnight, Instant.parse(receivedAt))).isEqualTo(outside);
    }

    @Test
    void disabledInboxIsNeverOutside() {
        TeamInbox inbox = weekdays();
        inbox.setOfficeHoursEnabled(false);

        assertThat(evaluator.isOutsideOfficeHours(inbox, Instant.parse("2026-11-01T03:00:00Z"))).isFalse();
    }

    @Test
    void missingScheduleIsNotOutside() {
        assertThat(evaluator.isOutsideOfficeHours(inbox(null, null, null, null), Instant.now())).isFalse();
        assertThat(evaluator.isOutsideOfficeHours(null, Instant.now())).isFalse();
    }

    @Test
    void acceptsValidSchedules() {
        assertThat(evaluator.isValidSchedule("MON,FRI", "08:00 AM", "05:30 PM", "Asia/Tokyo")).isTrue();
        assertThat(evaluator.isValidSchedule("sat", "22:00", "06:00", "UTC")).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "'', 08:00 AM, 05:30 PM, Asia/Tokyo",
            "' , ', 08:00 AM, 05:30 PM, Asia/Tokyo",
            "MON;TUE, 08:00 AM, 05:30 PM, Asia/Tokyo",
            "FUNDAY, 08:00 AM, 05:30 PM, Asia/Tokyo",
            "MON, 25:00, 05:30 PM, Asia/Tokyo",
            "MON, 08:00 AM, not-a-time, Asia/Tokyo",
            "MON, 08:00 AM, 08:00 AM, Asia/Tokyo",
            "MON, 08:00 AM, 08:00, Asia/Tokyo",
            "MON, 08:00 AM, 05:30 PM, Mars/Base",
            "MON, 08:00 AM, 05:30 PM, ''"
    })
    void rejectsInvalidSchedules(String days, String start, String end, String timezone) {
        assertThat(evaluator.isValidSchedule(days, start, end, timezone)).isFalse();
    }
}
