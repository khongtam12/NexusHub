package iuh.fit.channelservice.client;

import iuh.fit.channelservice.exception.FacebookApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FacebookApiClientTest {

    private static final String PAGE_TOKEN = "EAABVerySecretPageToken";

    @Test
    void loiTangMangKhongDuocDeLoPageToken() {
        FacebookApiClient client = new FacebookApiClient("http://127.0.0.1:1", "v24.0", 200, 200);

        assertThatThrownBy(() -> client.sendTextMessage(PAGE_TOKEN, "psid-1", "hi"))
                .isInstanceOf(FacebookApiException.class)
                .hasMessageNotContaining(PAGE_TOKEN);
    }

    @Test
    void tokenRongThiBaoLoiRoRangChuKhongGoiDiMeta() {
        FacebookApiClient client = new FacebookApiClient("http://127.0.0.1:1", "v24.0", 200, 200);

        assertThatThrownBy(() -> client.sendTextMessage(" ", "psid-1", "hi"))
                .isInstanceOf(FacebookApiException.class)
                .hasMessageContaining("Page Access Token");
    }

    @Test
    void responseCoErrorThiNemFacebookApiException() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = ("{\"error\":{\"message\":\"Invalid OAuth access token.\",\"code\":190}}")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(400, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            FacebookApiClient client = new FacebookApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "v24.0", 1000, 1000);

            FacebookApiException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                    FacebookApiException.class, () -> client.sendTextMessage(PAGE_TOKEN, "psid-1", "hi"));

            assertThat(thrown.getErrorCode()).isEqualTo(190);
            assertThat(thrown.getMessage()).contains("Invalid OAuth access token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void subscribePage_goiDungEndpointVaFields() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> path = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> auth = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> requestBody = new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = "{\"success\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            FacebookApiClient client = new FacebookApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "v24.0", 1000, 1000);

            client.subscribePage(PAGE_TOKEN, "messages,messaging_postbacks");

            assertThat(path.get()).isEqualTo("/v24.0/me/subscribed_apps");
            assertThat(auth.get()).isEqualTo("Bearer " + PAGE_TOKEN);
            assertThat(requestBody.get()).contains("messages,messaging_postbacks");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendTextMessage_coReplyToMidThiGuiReplyToChoMeta() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> requestBody = new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = "{\"message_id\":\"mid-new\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            FacebookApiClient client = new FacebookApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "v24.0", 1000, 1000);

            String mid = client.sendTextMessage(PAGE_TOKEN, "psid-1", "oke", "mid-original");

            assertThat(mid).isEqualTo("mid-new");
            assertThat(requestBody.get()).doesNotContain("\"reply_to\"");

        } finally {
            server.stop(0);
        }
    }
}
