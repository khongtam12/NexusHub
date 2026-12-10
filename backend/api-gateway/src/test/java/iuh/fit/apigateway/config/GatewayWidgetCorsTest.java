package iuh.fit.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayWidgetCorsTest {
    private static final String WIDGET_SITE = "http://localhost:3001";
    private static final String DASHBOARD = "https://dashboard.example.com";
    private static final String API = "https://api.example.com";
    private static final String CONFIG = "/api/v1/public/widget/config/channel";

    @Test
    void websiteCanLoadWidgetConfigWithoutCookieCors() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get(API + CONFIG).header(HttpHeaders.ORIGIN, WIDGET_SITE));
        assertThat(process(true, exchange)).isTrue();
        assertThat(exchange.getResponse().getHeaders().getAccessControlAllowOrigin()).isEqualTo("*");
        assertThat(exchange.getResponse().getHeaders().containsKey(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS))
                .isFalse();
    }

    @Test
    void widgetCanReadRetryAfterAcrossOrigins() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.post(API + "/api/v1/public/widget/messages")
                .header(HttpHeaders.ORIGIN, WIDGET_SITE));
        assertThat(process(true, exchange)).isTrue();
        assertThat(exchange.getResponse().getHeaders().getAccessControlExposeHeaders())
                .contains(HttpHeaders.RETRY_AFTER);
    }

    @Test
    void reactionPreflightAllowsWidgetHeadersAndPostOnly() {
        String reactions = "/api/v1/public/widget/messages/message/reactions";
        assertThat(process(true, preflight(reactions, "POST", "content-type,x-widget-visitor-token,x-widget-session"))).isTrue();
        assertThat(process(true, preflight(reactions, "GET", "x-widget-visitor-token"))).isFalse();
        assertThat(process(true, preflight(reactions, "POST", "authorization"))).isFalse();
    }

    @Test
    void doesNotOpenDashboardOrRetiredUploadAndCanBeTurnedOff() {
        var widgetConfig = MockServerWebExchange.from(MockServerHttpRequest.get(API + CONFIG).header(HttpHeaders.ORIGIN, WIDGET_SITE));
        assertThat(process(false, widgetConfig)).isFalse();
        assertThat(process(true, preflight("/api/v1/public/widget/presigned-url", "POST", "content-type"))).isFalse();
        var dashboard = MockServerWebExchange.from(MockServerHttpRequest.get(API + "/api/v1/auth/me")
                .header(HttpHeaders.ORIGIN, DASHBOARD));
        assertThat(process(true, dashboard)).isTrue();
        assertThat(dashboard.getResponse().getHeaders().getAccessControlAllowOrigin()).isEqualTo(DASHBOARD);
        assertThat(dashboard.getResponse().getHeaders().getAccessControlAllowCredentials()).isTrue();
    }

    private static MockServerWebExchange preflight(String path, String method, String headers) {
        return MockServerWebExchange.from(MockServerHttpRequest.options(API + path)
                .header(HttpHeaders.ORIGIN, WIDGET_SITE)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, headers));
    }

    private static boolean process(boolean enabled, MockServerWebExchange exchange) {
        var config = new SecurityConfig();
        ReflectionTestUtils.setField(config, "allowedOrigins", DASHBOARD);
        ReflectionTestUtils.setField(config, "widgetCorsEnabled", enabled);
        return new DefaultCorsProcessor().process(config.corsConfigurationSource().getCorsConfiguration(exchange), exchange);
    }
}
