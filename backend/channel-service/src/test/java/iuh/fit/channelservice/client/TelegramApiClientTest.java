package iuh.fit.channelservice.client;

import iuh.fit.channelservice.exception.TelegramApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TelegramApiClientTest {

    private static final String BOT_TOKEN = "8710287295:AAE9FJsfhRUvhwBUCgSW9bbSftnFSgugwrw";

    @Test
    void loiTangMangKhongDuocDeLoBotToken() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        assertThatThrownBy(() -> client.getMe(BOT_TOKEN))
                .isInstanceOf(TelegramApiException.class)
                .hasMessageNotContaining(BOT_TOKEN)
                .hasNoCause();
    }

    @Test
    void loiTangMangVanGiuDuocNgucanhDeChanDoan() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        assertThatThrownBy(() -> client.setWebhook(BOT_TOKEN, "https://example.com/hook", "secret", 1))
                .isInstanceOf(TelegramApiException.class)
                .hasMessageContaining("setWebhook");
    }

    @Test
    void tokenRongThiBaoLoiRoRangChuKhongGoiDiTelegram() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        assertThatThrownBy(() -> client.getMe("  "))
                .isInstanceOf(TelegramApiException.class)
                .hasMessageContaining("Thiếu bot token");
    }

    @Test
    void loi429ThiDocDuocMaLoiVaRetryAfter() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = ("{\"ok\":false,\"error_code\":429,\"description\":\"Too Many Requests: retry after 7\","
                    + "\"parameters\":{\"retry_after\":7}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            TelegramApiException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                    TelegramApiException.class, () -> client.sendMessage(BOT_TOKEN, "555", "hi", null));

            assertThat(thrown.getErrorCode()).isEqualTo(429);
            assertThat(thrown.getRetryAfterSeconds()).isEqualTo(7);
        } finally {
            server.stop(0);
        }
    }

    private String capturedSendMessageBody(Long replyToMessageId) throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> captured =
                new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.set(new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = "{\"ok\":true,\"result\":{\"message_id\":99}}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);
            assertThat(client.sendMessage(BOT_TOKEN, "555", "hi", replyToMessageId).getMessageId())
                    .isEqualTo(99L);
            return captured.get();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendMessageCoReply_thiGuiReplyParameters() throws Exception {
        String body = capturedSendMessageBody(42L);

        assertThat(body).contains("\"reply_parameters\"").contains("\"message_id\":42")
                .contains("\"allow_sending_without_reply\":true");
    }

    @Test
    void sendMessageKhongReply_thiKhongGuiReplyParameters() throws Exception {
        assertThat(capturedSendMessageBody(null)).doesNotContain("reply_parameters");
    }

    @Test
    void stackTraceCuaLoiCungKhongChuaToken() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        TelegramApiException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                TelegramApiException.class, () -> client.getMe(BOT_TOKEN));

        java.io.StringWriter writer = new java.io.StringWriter();
        thrown.printStackTrace(new java.io.PrintWriter(writer));
        assertThat(writer.toString()).doesNotContain(BOT_TOKEN);
    }
}
