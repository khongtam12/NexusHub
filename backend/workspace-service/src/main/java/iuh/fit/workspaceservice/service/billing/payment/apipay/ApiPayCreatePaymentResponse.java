package iuh.fit.workspaceservice.service.billing.payment.apipay;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
record ApiPayCreatePaymentResponse(Data data, Integer statusCode, String timestamp) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Data(
            String publicId,
            String payUrl,
            String qrUrl,
            String bankCode,
            String accountNumber,
            String amount,
            String content) {
    }
}
