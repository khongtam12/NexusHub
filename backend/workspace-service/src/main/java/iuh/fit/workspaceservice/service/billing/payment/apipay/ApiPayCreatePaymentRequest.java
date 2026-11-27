package iuh.fit.workspaceservice.service.billing.payment.apipay;

record ApiPayCreatePaymentRequest(String bankPublicId, String amount, String content) {
}
