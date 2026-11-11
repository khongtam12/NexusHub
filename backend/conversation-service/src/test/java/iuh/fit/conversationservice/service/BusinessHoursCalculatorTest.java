package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.TeamInbox;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BusinessHoursCalculatorTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final BusinessHoursCalculator calculator = new BusinessHoursCalculator(new OfficeHoursEvaluator());

    /** 2026-11-02 là thứ Hai. */
    private static Instant at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, HCM).toInstant();
    }

    private static TeamInbox inbox(String days, String start, String end) {
        TeamInbox inbox = new TeamInbox();
        inbox.setId("inbox-1");
        inbox.setOfficeHoursEnabled(true);
        inbox.setWorkingDays(days);
        inbox.setStartTime(start);
        inbox.setEndTime(end);
        inbox.setTimezone("Asia/Ho_Chi_Minh");
        return inbox;
    }

    private static final String WEEKDAYS = "MON,TUE,WED,THU,FRI";

    @Nested
    class Calendar247 {

        @Test
        void nullInboxAddsPlainMinutes() {
            assertThat(calculator.addMinutes(null, at(2, 10, 0), 90)).isEqualTo(at(2, 11, 30));
        }

        @Test
        void officeHoursDisabledAddsPlainMinutes() {
            TeamInbox inbox = inbox(WEEKDAYS, "09:00", "17:00");
            inbox.setOfficeHoursEnabled(false);
            assertThat(calculator.addMinutes(inbox, at(7, 10, 0), 60)).isEqualTo(at(7, 11, 0)); // thứ Bảy
        }

        @Test
        void invalidConfigFallsBackTo247() {
            assertThat(calculator.addMinutes(inbox("", "09:00", "17:00"), at(2, 10, 0), 30)).isEqualTo(at(2, 10, 30));
            assertThat(calculator.addMinutes(inbox(WEEKDAYS, "abc", "17:00"), at(2, 10, 0), 30)).isEqualTo(at(2, 10, 30));
        }

        @Test
        void zeroMinutesReturnsStartAndNegativeIsRejected() {
            assertThat(calculator.addMinutes(null, at(2, 10, 0), 0)).isEqualTo(at(2, 10, 0));
            assertThatThrownBy(() -> calculator.addMinutes(null, at(2, 10, 0), -1))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class DayShift {

        private final TeamInbox inbox = inbox(WEEKDAYS, "09:00", "17:00");

        @Test
        void withinSameShift() {
            assertThat(calculator.addMinutes(inbox, at(2, 10, 0), 120)).isEqualTo(at(2, 12, 0));
        }

        @Test
        void endingExactlyAtCloseStaysOnSameDay() {
            assertThat(calculator.addMinutes(inbox, at(2, 16, 0), 60)).isEqualTo(at(2, 17, 0));
        }

        @Test
        void carriesOverToNextWorkingDay() {
            // 16:00 thứ Hai + 2h: 1h còn lại của thứ Hai, 1h sáng thứ Ba
            assertThat(calculator.addMinutes(inbox, at(2, 16, 0), 120)).isEqualTo(at(3, 10, 0));
        }

        @Test
        void startBeforeOpeningWaitsForOpening() {
            assertThat(calculator.addMinutes(inbox, at(2, 7, 30), 30)).isEqualTo(at(2, 9, 30));
        }

        @Test
        void startAfterClosingStartsNextDay() {
            assertThat(calculator.addMinutes(inbox, at(2, 20, 0), 30)).isEqualTo(at(3, 9, 30));
        }

        @Test
        void skipsWeekend() {
            // 16:30 thứ Sáu + 1h: 30 phút thứ Sáu, 30 phút sáng thứ Hai tuần sau
            assertThat(calculator.addMinutes(inbox, at(6, 16, 30), 60)).isEqualTo(at(9, 9, 30));
        }

        @Test
        void startOnWeekendWaitsForMonday() {
            assertThat(calculator.addMinutes(inbox, at(8, 12, 0), 60)).isEqualTo(at(9, 10, 0)); // Chủ nhật
        }

        @Test
        void spansSeveralWorkingDays() {
            // 3 ngày làm việc trọn (3 x 8h) tính từ đầu ca thứ Hai kết thúc lúc 17:00 thứ Tư
            assertThat(calculator.addMinutes(inbox, at(2, 9, 0), 3 * 8 * 60)).isEqualTo(at(4, 17, 0));
        }

        @Test
        void acceptsTwelveHourFormatAndLowercaseDays() {
            TeamInbox twelveHour = inbox("mon, tue, wed, thu, fri", "09:00 AM", "05:00 PM");
            assertThat(calculator.addMinutes(twelveHour, at(2, 16, 0), 120)).isEqualTo(at(3, 10, 0));
        }
    }

    @Nested
    class OvernightShift {

        // Ca đêm 22:00 -> 06:00, ca thuộc về ngày bắt đầu
        private final TeamInbox inbox = inbox(WEEKDAYS, "22:00", "06:00");

        @Test
        void withinShiftAcrossMidnight() {
            assertThat(calculator.addMinutes(inbox, at(2, 23, 0), 120)).isEqualTo(at(3, 1, 0));
        }

        @Test
        void afterMidnightPartOfPreviousDayShiftCounts() {
            // 02:00 thứ Ba thuộc ca bắt đầu 22:00 thứ Hai
            assertThat(calculator.addMinutes(inbox, at(3, 2, 0), 60)).isEqualTo(at(3, 3, 0));
        }

        @Test
        void daytimeWaitsForEveningShift() {
            assertThat(calculator.addMinutes(inbox, at(3, 12, 0), 30)).isEqualTo(at(3, 22, 30));
        }

        @Test
        void fridayNightShiftEndsSaturdayMorningThenSkipsToMondayNight() {
            // Ca tối thứ Sáu 22:00 -> 06:00 thứ Bảy (8h). 9h cần: 8h ca thứ Sáu + 1h ca tối thứ Hai
            assertThat(calculator.addMinutes(inbox, at(6, 22, 0), 9 * 60)).isEqualTo(at(9, 23, 0));
        }
    }

    @Nested
    class Others {

        @Test
        void sameStartAndEndMeansWholeWorkingDay() {
            TeamInbox inbox = inbox("MON,TUE", "00:00", "00:00");
            // 23:00 thứ Ba + 2h: 1h thứ Ba, rồi bỏ qua thứ Tư..Chủ nhật, 1h sáng thứ Hai tuần sau
            assertThat(calculator.addMinutes(inbox, at(3, 23, 0), 120)).isEqualTo(at(9, 1, 0));
        }

        @Test
        void usesInboxTimezone() {
            TeamInbox utcInbox = inbox(WEEKDAYS, "09:00", "17:00");
            utcInbox.setTimezone("UTC");
            Instant mondayTenUtc = ZonedDateTime.of(2026, 11, 2, 10, 0, 0, 0, ZoneOffset.UTC).toInstant();
            Instant expected = ZonedDateTime.of(2026, 11, 3, 10, 0, 0, 0, ZoneOffset.UTC).toInstant();
            assertThat(calculator.addMinutes(utcInbox, mondayTenUtc, 8 * 60)).isEqualTo(expected);
        }

        @Test
        void handlesDaylightSavingTransition() {
            // New York chuyển giờ mùa đông ngày Chủ nhật 2026-11-01; ca 09:00-17:00 vẫn là 8h mỗi ngày
            TeamInbox ny = inbox(WEEKDAYS, "09:00", "17:00");
            ny.setTimezone("America/New_York");
            ZoneId nyZone = ZoneId.of("America/New_York");
            Instant fridayFour = ZonedDateTime.of(2026, 10, 30, 16, 0, 0, 0, nyZone).toInstant();
            Instant mondayTen = ZonedDateTime.of(2026, 11, 2, 10, 0, 0, 0, nyZone).toInstant();
            assertThat(calculator.addMinutes(ny, fridayFour, 120)).isEqualTo(mondayTen);
        }
    }
}
