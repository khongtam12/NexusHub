package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.PlanPrice;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class PlanPriceCalculator {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    public static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    public static final BigDecimal MAX_DISCOUNT_PERCENT = new BigDecimal("99.99");
    public static final BigDecimal MAX_TAX_PERCENT = new BigDecimal("100.00");

    private PlanPriceCalculator() {
    }

    public record PriceBreakdown(
            long subtotalMinor,
            BigDecimal discountPercent,
            long discountMinor,
            BigDecimal taxPercent,
            long taxMinor,
            long totalMinor) {
    }

    public static BigDecimal validateDiscountPercent(BigDecimal raw) {
        return validatePercent(raw, MAX_DISCOUNT_PERCENT, "Tỷ lệ giảm giá");
    }

    public static BigDecimal validateTaxPercent(BigDecimal raw) {
        return validatePercent(raw, MAX_TAX_PERCENT, "Thuế suất");
    }

    private static BigDecimal validatePercent(BigDecimal raw, BigDecimal max, String label) {
        if (raw == null) {
            return ZERO;
        }
        if (raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(max) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    label + " phải nằm trong khoảng 0 đến " + max.toPlainString() + "%");
        }
        BigDecimal stripped = raw.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    label + " chỉ hỗ trợ tối đa 2 chữ số thập phân");
        }
        return raw.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static PriceBreakdown calculate(PlanPrice price) {
        if (price == null || price.getAmountMinor() == null) {
            throw new IllegalArgumentException("PlanPrice and amountMinor are required");
        }
        return calculate(price.getAmountMinor(), price.getDiscountPercent(), price.getTaxPercent());
    }

    public static PriceBreakdown calculate(long subtotalMinor, BigDecimal discountPercent, BigDecimal taxPercent) {
        if (subtotalMinor < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá gói không được âm");
        }
        BigDecimal normalizedDiscount = discountPercent == null
                ? ZERO
                : discountPercent.setScale(2, RoundingMode.HALF_UP);
        BigDecimal normalizedTax = taxPercent == null
                ? ZERO
                : taxPercent.setScale(2, RoundingMode.HALF_UP);

        long discountMinor = BigDecimal.valueOf(subtotalMinor)
                .multiply(normalizedDiscount)
                .divide(ONE_HUNDRED, 0, RoundingMode.HALF_UP)
                .longValueExact();
        long taxableMinor = subtotalMinor - discountMinor;
        long taxMinor = BigDecimal.valueOf(taxableMinor)
                .multiply(normalizedTax)
                .divide(ONE_HUNDRED, 0, RoundingMode.HALF_UP)
                .longValueExact();
        long totalMinor = taxableMinor + taxMinor;

        return new PriceBreakdown(
                subtotalMinor,
                normalizedDiscount,
                discountMinor,
                normalizedTax,
                taxMinor,
                totalMinor);
    }
}
