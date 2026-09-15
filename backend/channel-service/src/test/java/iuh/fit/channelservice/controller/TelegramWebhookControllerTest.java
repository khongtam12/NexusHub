package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.service.WebhookRateLimiter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TelegramWebhookControllerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String SECRET = "secret-dung";
    private static final String BODY = "{\"update_id\":1,\"message\":{\"message_id\":2,\"text\":\"hi\"}}";

    @Mock
    private TelegramService telegramService;
    @Mock
    private WebhookRateLimiter rateLimiter;
    @Mock
    private ObjectMapper objectMapper;

    private TelegramWebhookController controller() {
        when(rateLimiter.tryAcquire(anyString())).thenReturn(true);
        return new TelegramWebhookController(telegramService, rateLimiter, objectMapper);
    }

    private MockHttpServletRequest request(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/api/v1/public/telegram/webhook/" + CHANNEL_ID);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void saiSecret_thiKhongParseBody() {
        doThrow(new InvalidWebhookSecretException("sai secret"))
                .when(telegramService).assertWebhookSecret(eq(CHANNEL_ID), anyString());

        ResponseEntity<Void> response = controller()
                .receiveUpdate(CHANNEL_ID, "secret-sai", request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(objectMapper, never()).readValue(anyString(), eq(TelegramUpdate.class));
        verify(telegramService, never()).handleUpdate(anyString(), any(), anyString());
    }

    @Test
    void dungSecret_thiParseVaXuLy() {
        TelegramUpdate update = new TelegramUpdate();
        when(objectMapper.readValue(anyString(), eq(TelegramUpdate.class))).thenReturn(update);

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(telegramService).handleUpdate(CHANNEL_ID, update, SECRET);
    }

    @Test
    void vuotGioiHan_thiTra429VaKhongXuLyUpdate() {
        when(rateLimiter.tryAcquire(CHANNEL_ID)).thenReturn(false);
        TelegramWebhookController controller = new TelegramWebhookController(
                telegramService, rateLimiter, objectMapper);

        ResponseEntity<Void> response = controller.receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        verify(objectMapper, never()).readValue(anyString(), eq(TelegramUpdate.class));
        verify(telegramService, never()).handleUpdate(anyString(), any(), anyString());
    }

    @Test
    void saiSecret_thiKhongTinhVaoGioiHanCuaKenh() {
        doThrow(new InvalidWebhookSecretException("sai secret"))
                .when(telegramService).assertWebhookSecret(eq(CHANNEL_ID), anyString());

        controller().receiveUpdate(CHANNEL_ID, "secret-sai", request(BODY));

        verify(rateLimiter, never()).tryAcquire(anyString());
    }

    @Test
    void bodyQuaLon_thiTra413TruocKhiDocGiCa() {
        MockHttpServletRequest request = request("x".repeat(128 * 1024));

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        verify(telegramService, never()).assertWebhookSecret(anyString(), anyString());
    }

    @Test
    void loiXuLy_thiVanTra200VaGhiLaiVaoKenh() {
        TelegramUpdate update = new TelegramUpdate();
        when(objectMapper.readValue(anyString(), eq(TelegramUpdate.class))).thenReturn(update);
        doThrow(new IllegalStateException("contact-service chết"))
                .when(telegramService).handleUpdate(anyString(), any(), anyString());

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(telegramService).recordInboundFailure(eq(CHANNEL_ID), anyString());
    }

    @Test
    void databaseLoiLucKiemTraSecret_thiTra503DeTelegramGuiLai() {
        doThrow(new DataAccessResourceFailureException("Connection refused"))
                .when(telegramService).assertWebhookSecret(eq(CHANNEL_ID), anyString());

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verify(telegramService, never()).handleUpdate(anyString(), any(), anyString());
    }

    @Test
    void kenhKhongTonTai_thiTra200() {
        doThrow(new IllegalArgumentException("Không tìm thấy kênh Telegram: " + CHANNEL_ID))
                .when(telegramService).assertWebhookSecret(eq(CHANNEL_ID), anyString());

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void databaseLoiLucXuLyUpdate_thiTra503() {
        when(objectMapper.readValue(anyString(), eq(TelegramUpdate.class))).thenReturn(new TelegramUpdate());
        doThrow(new DataAccessResourceFailureException("Connection refused"))
                .when(telegramService).handleUpdate(anyString(), any(), anyString());

        ResponseEntity<Void> response = controller().receiveUpdate(CHANNEL_ID, SECRET, request(BODY));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
