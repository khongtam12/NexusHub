package iuh.fit.notificationservice.provider;


public interface MailOAuthProvider {
    String providerName();
    String buildAuthorizationUrl(String tenantId, String redirectUri, String state);
    MailOAuthResult exchangeCode(String code, String redirectUri);
}
