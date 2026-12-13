package iuh.fit.workspaceservice.service.billing;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlanPriceCalculatorTest {

    @Test
    void calculate_zeroDiscountAndZeroTax_returnsSubtotalUnchanged() {
        var breakdown = PlanPriceCalculator.calculate(499_000L, BigDecimal.ZERO, BigDecimal.ZERO);

        assertThat(breakdown.subtotalMinor()).isEqualTo(499_000L);
        assertThat(breakdown.discountMinor()).isEqualTo(0L);
        assertThat(breakdown.taxMinor()).isEqualTo(0L);
        assertThat(breakdown.totalMinor()).isEqualTo(499_000L);
    }

    @Test
    void calculate_appliesDiscountThenTaxWithHalfUpRounding() {
        // 499,000 - 10% (49,900) = 449,100; 449,100 * 8% = 35,928; total = 485,028
        var breakdown = PlanPriceCalculator.calculate(
                499_000L, new BigDecimal("10"), new BigDecimal("8"));

        assertThat(breakdown.subtotalMinor()).isEqualTo(499_000L);
        assertThat(breakdown.discountMinor()).isEqualTo(49_900L);
        assertThat(breakdown.taxMinor()).isEqualTo(35_928L);
        assertThat(breakdown.totalMinor()).isEqualTo(485_028L);
    }

    @Test
    void calculate_smallAmountWithMaxDiscountRoundsToZero_soAdminValidationMustReject() {
        // 10 * 99.99% = 9.999 -> HALF_UP rounds discount to 10 -> total = 0
        var breakdown = PlanPriceCalculator.calculate(
                10L, new BigDecimal("99.99"), BigDecimal.ZERO);

        assertThat(breakdown.discountMinor()).isEqualTo(10L);
        assertThat(breakdown.totalMinor()).isEqualTo(0L);
    }

    @Test
    void validatePercent_rejectsOutOfRangeAndMoreThanTwoDecimals() {
        assertThatThrownBy(() -> PlanPriceCalculator.validateDiscountPercent(new BigDecimal("-0.01")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> PlanPriceCalculator.validateDiscountPercent(new BigDecimal("100")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> PlanPriceCalculator.validateDiscountPercent(new BigDecimal("12.345")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> PlanPriceCalculator.validateTaxPercent(new BigDecimal("100.01")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(PlanPriceCalculator.validateDiscountPercent(new BigDecimal("99.99")))
                .isEqualByComparingTo("99.99");
        assertThat(PlanPriceCalculator.validateTaxPercent(new BigDecimal("100")))
                .isEqualByComparingTo("100.00");
    }
}

