package iuh.fit.conversationservice.service.report;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportFilterTest {

    @Test
    void convertsLocalDaysToUtcBoundsOfTheWorkspaceTimezone() {
        ReportFilter filter = ReportFilter.of("tenant-1", "2026-10-01", "2026-10-02", "Asia/Ho_Chi_Minh",
                null, null, null);

        assertThat(filter.fromUtc()).isEqualTo(LocalDateTime.of(2026, 9, 30, 17, 0));
        assertThat(filter.toUtc()).isEqualTo(LocalDateTime.of(2026, 10, 2, 17, 0));
        assertThat(filter.days()).isEqualTo(2);
    }

    @Test
    void defaultsToTheLastSevenDaysInUtc() {
        ReportFilter filter = ReportFilter.of("tenant-1", null, null, " ", null, null, null);

        assertThat(filter.zone()).isEqualTo(ZoneId.of("UTC"));
        assertThat(filter.toDate()).isEqualTo(LocalDate.now(ZoneId.of("UTC")));
        assertThat(filter.days()).isEqualTo(7);
    }

    @Test
    void blankOptionalFiltersBecomeNull() {
        ReportFilter filter = ReportFilter.of("tenant-1", "2026-10-01", "2026-10-01", "UTC", "", " ", "agent-1");

        assertThat(filter.inboxId()).isNull();
        assertThat(filter.channelType()).isNull();
        assertThat(filter.agentId()).isEqualTo("agent-1");
    }

    @Test
    void previousPeriodHasTheSameLengthAndEndsTheDayBefore() {
        ReportFilter previous = ReportFilter.of("tenant-1", "2026-10-08", "2026-10-14", "UTC", null, null, null)
                .previousPeriod();

        assertThat(previous.fromDate()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(previous.toDate()).isEqualTo(LocalDate.of(2026, 10, 7));
    }

    @Test
    void allowsExactlyTheMaximumRange() {
        ReportFilter filter = ReportFilter.of("tenant-1", "2025-10-11", "2026-10-11", "UTC", null, null, null);

        assertThat(filter.days()).isEqualTo(ReportFilter.MAX_DAYS);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-10-02, 2026-10-01, UTC",
            "2025-10-10, 2026-10-11, UTC",
            "2026-13-01, 2026-10-01, UTC",
            "2026-10-01, 2026-10-01, Mars/Base",
            "2026-10-01, 2026-10-01, +07:00"
    })
    void rejectsInvalidFilters(String from, String to, String tz) {
        assertThatThrownBy(() -> ReportFilter.of("tenant-1", from, to, tz, null, null, null))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_REPORT_FILTER));
    }

    @Test
    void rejectsMissingTenant() {
        assertThatThrownBy(() -> ReportFilter.of(" ", null, null, null, null, null, null))
                .isInstanceOf(AppException.class);
    }
}
