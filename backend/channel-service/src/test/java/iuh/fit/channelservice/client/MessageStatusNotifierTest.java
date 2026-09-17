package iuh.fit.channelservice.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class MessageStatusNotifierTest {

    private HttpServer server;
    private final List<String> received = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/messages", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " " + body);
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void baoLoiGui_guiPatchDungDuongDanVaTrangThai() {
        new MessageStatusNotifier(baseUrl()).failed("msg-1");

        assertThat(received).singleElement().satisfies(request -> {
            assertThat(request).startsWith("PATCH /api/v1/messages/msg-1/status");
            assertThat(request).contains("\"status\":\"FAILED\"");
        });
    }

    @Test
    void baoDaNhan_guiTrangThaiDelivered() {
        new MessageStatusNotifier(baseUrl()).delivered("msg-2");

        assertThat(received).singleElement().satisfies(request ->
                assertThat(request).contains("\"status\":\"DELIVERED\""));
    }

    @Test
    void messageServiceKhongTruyCapDuoc_thiKhongNemLoi() {
        new MessageStatusNotifier("http://127.0.0.1:1").delivered("msg-3");
    }
}
