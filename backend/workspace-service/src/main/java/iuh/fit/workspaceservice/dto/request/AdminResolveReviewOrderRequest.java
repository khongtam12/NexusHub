package iuh.fit.workspaceservice.dto.request;

public record AdminResolveReviewOrderRequest(
        Resolution resolution,
        String reason,
        String refundReference) {

    public enum Resolution {
        RECORD_EXTERNAL_REFUND,
        RETRY_FULFILLMENT
    }
}
