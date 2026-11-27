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

    private com.sun.net.httpserver.HttpServer fileServer(java.util.concurrent.atomic.AtomicReference<String> path,
            int status, byte[] body) throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            if (body == null) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        return server;
    }

    @Test
    void downloadFile_goiDungDuongDanVaTraNoiDung() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> path = new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = fileServer(path, 200, new byte[] {7, 8, 9});
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            byte[] bytes = client.downloadFile(BOT_TOKEN, "photos/file_1.jpg", 100).bytes();

            assertThat(bytes).containsExactly(7, 8, 9);
            assertThat(path.get()).isEqualTo("/file/bot" + BOT_TOKEN + "/photos/file_1.jpg");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void downloadFileLoi_thiKhongLoTokenTrongThongBaoVaStackTrace() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> path = new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = fileServer(path, 404, null);
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            Throwable thrown = org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                    () -> client.downloadFile(BOT_TOKEN, "photos/missing.jpg", 100));

            java.io.StringWriter writer = new java.io.StringWriter();
            thrown.printStackTrace(new java.io.PrintWriter(writer));
            assertThat(writer.toString()).doesNotContain(BOT_TOKEN);
            assertThat(iuh.fit.channelservice.util.FailureClassifier.isPermanentFailure(thrown)).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void downloadFileMatKetNoi_thiKhongLoToken() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        Throwable thrown = org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                () -> client.downloadFile(BOT_TOKEN, "photos/file_1.jpg", 100));

        java.io.StringWriter writer = new java.io.StringWriter();
        thrown.printStackTrace(new java.io.PrintWriter(writer));
        assertThat(writer.toString()).doesNotContain(BOT_TOKEN);
    }

    @Test
    void downloadFileThieuDuongDan_thiBaoLoiVinhVien() {
        TelegramApiClient client = new TelegramApiClient("http://127.0.0.1:1", 200, 200);

        Throwable thrown = org.junit.jupiter.api.Assertions.assertThrows(TelegramApiException.class,
                () -> client.downloadFile(BOT_TOKEN, null, 100));

        assertThat(iuh.fit.channelservice.util.FailureClassifier.isPermanentFailure(thrown)).isTrue();
    }

    @Test
    void sendMedia_guiMultipartCoChatIdVaFile() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> path = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> contentType =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<byte[]> body = new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            body.set(exchange.getRequestBody().readAllBytes());
            byte[] response = "{\"ok\":true,\"result\":{\"message_id\":77}}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            Long messageId = client.sendMedia(BOT_TOKEN, "sendDocument", "document", "555",
                    new byte[] {65, 66, 67}, "hợp đồng.pdf", "application/pdf").getMessageId();

            String raw = new String(body.get(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(messageId).isEqualTo(77L);
            assertThat(path.get()).isEqualTo("/bot" + BOT_TOKEN + "/sendDocument");
            assertThat(contentType.get()).startsWith("multipart/form-data");
            assertThat(raw).contains("name=\"chat_id\"").contains("555")
                    .contains("name=\"document\"").contains("Content-Type: application/pdf").contains("ABC");
            assertThat(raw).containsAnyOf("hợp đồng.pdf", "filename*=UTF-8''h%E1%BB%A3p%20%C4%91%E1%BB%93ng.pdf");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendMediaBiTuChoi_thiDocMaLoiVaKhongLoToken() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] response = "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: PHOTO_INVALID_DIMENSIONS\"}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(400, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            TelegramApiException thrown = org.junit.jupiter.api.Assertions.assertThrows(TelegramApiException.class,
                    () -> client.sendMedia(BOT_TOKEN, "sendPhoto", "photo", "555", new byte[] {1}, "a.png",
                            "image/png"));

            assertThat(thrown.getErrorCode()).isEqualTo(400);
            assertThat(thrown.getMessage()).contains("PHOTO_INVALID_DIMENSIONS").doesNotContain(BOT_TOKEN);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void setWebhook_dangKyNhanTinVaCamXuc() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> captured =
                new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.set(new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = "{\"ok\":true,\"result\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);

            client.setWebhook(BOT_TOKEN, "https://example.com/hook", "secret", 1);

            assertThat(captured.get()).contains("\"allowed_updates\":[\"message\",\"message_reaction\"]");
        } finally {
            server.stop(0);
        }
    }

    private String capturedReactionBody(String emoji) throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> captured =
                new java.util.concurrent.atomic.AtomicReference<>();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.set(exchange.getRequestURI().getPath() + " " + new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8));
            byte[] body = "{\"ok\":true,\"result\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            TelegramApiClient client = new TelegramApiClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000);
            client.setMessageReaction(BOT_TOKEN, "555", 42L, emoji);
            return captured.get();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void setMessageReaction_guiMotEmoji() throws Exception {
        String captured = capturedReactionBody("👍");

        assertThat(captured).startsWith("/bot" + BOT_TOKEN + "/setMessageReaction ")
                .contains("\"chat_id\":\"555\"").contains("\"message_id\":42")
                .contains("\"type\":\"emoji\"").contains("👍");
    }

    @Test
    void setMessageReactionNull_thiGuiDanhSachRongDeGo() throws Exception {
        assertThat(capturedReactionBody(null)).contains("\"reaction\":[]");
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

    private static final class Captured {
        String path;
        String contentType;
        String body;
    }

    private Captured capture(java.util.function.Consumer<TelegramApiClient> action) throws Exception {
        Captured captured = new Captured();
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            captured.path = exchange.getRequestURI().getPath();
            captured.contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            captured.body = new String(exchange.getRequestBody().readAllBytes(),
                    java.nio.charset.StandardCharsets.ISO_8859_1);
            byte[] response = "{\"ok\":true,\"result\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            action.accept(new TelegramApiClient("http://127.0.0.1:" + server.getAddress().getPort(), 1000, 1000));
            return captured;
        } finally {
            server.stop(0);
        }
    }

    @Test
    void setMyName_guiTenBot() throws Exception {
        Captured captured = capture(client -> client.setMyName(BOT_TOKEN, "Brand B"));

        assertThat(captured.path).isEqualTo("/bot" + BOT_TOKEN + "/setMyName");
        assertThat(captured.contentType).startsWith("application/json");
        assertThat(captured.body).isEqualTo("{\"name\":\"Brand B\"}");
    }

    @Test
    void setMyProfilePhoto_guiMultipartVoiAttachVaFileJpeg() throws Exception {
        Captured captured = capture(client -> client.setMyProfilePhoto(BOT_TOKEN, new byte[] {65, 66, 67}));

        assertThat(captured.path).isEqualTo("/bot" + BOT_TOKEN + "/setMyProfilePhoto");
        assertThat(captured.contentType).startsWith("multipart/form-data");
        assertThat(captured.body)
                .contains("name=\"photo\"")
                .contains("{\"type\":\"static\",\"photo\":\"attach://brand_logo\"}")
                .contains("name=\"brand_logo\"")
                .contains("Content-Type: image/jpeg")
                .contains("ABC");
    }
}
