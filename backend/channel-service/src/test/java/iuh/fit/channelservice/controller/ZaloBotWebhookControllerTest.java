package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.WebhookRateLimiter;
import iuh.fit.channelservice.service.ZaloBotService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ZaloBotWebhookControllerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String BODY = "{\"event_name\":\"message.text.received\",\"message\":{\"message_id\":\"m1\","
            + "\"from\":{\"id\":\"u1\",\"display_name\":\"Lan\"},\"chat\":{\"id\":\"u1\",\"chat_type\":\"PRIVATE\"},"
            + "\"text\":\"hi\"}}";

    private final ZaloBotService service = mock(ZaloBotService.class);
    private final WebhookRateLimiter rateLimiter = mock(WebhookRateLimiter.class);
    private final ZaloBotWebhookController controller = new ZaloBotWebhookController(service, rateLimiter,
            JsonMapper.builder().build());
    private final TenantChannel channel = TenantChannel.builder().id(CHANNEL_ID).channelType(ChannelType.ZALO_BOT)
            .build();

    @BeforeEach
    void setUp() {
        when(rateLimiter.tryAcquire(anyString(), anyString())).thenReturn(true);
    }

    private MockHttpServletRequest request(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/api/v1/public/zalo-bot/webhook/" + CHANNEL_ID);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void wrongSecretIsRejectedWithoutProcessing() {
        doThrow(new InvalidWebhookSecretException("sai")).when(service).assertWebhookSecret(eq(CHANNEL_ID), any());

        assertThat(controller.receiveUpdate(CHANNEL_ID, "sai", request(BODY)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(service, never()).handleUpdate(any(), any());
    }

    @Test
    void validSecretParsesAndHandlesEvent() {
        when(service.assertWebhookSecret(CHANNEL_ID, "dung")).thenReturn(channel);

        assertThat(controller.receiveUpdate(CHANNEL_ID, "dung", request(BODY)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        verify(service).handleUpdate(eq(channel), any(ZaloBotUpdate.class));
    }

    @Test
    void oversizedBodyIsRejected() {
        MockHttpServletRequest request = request("x".repeat(70 * 1024));

        assertThat(controller.receiveUpdate(CHANNEL_ID, "dung", request).getStatusCode())
                .isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        verify(service, never()).assertWebhookSecret(anyString(), any());
    }

    @Test
    void processingFailureIsRecordedAndStillAcknowledged() {
        when(service.assertWebhookSecret(CHANNEL_ID, "dung")).thenReturn(channel);
        doThrow(new IllegalStateException("contact-service lỗi")).when(service).handleUpdate(eq(channel), any());

        assertThat(controller.receiveUpdate(CHANNEL_ID, "dung", request(BODY)).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        verify(service).recordInboundFailure(CHANNEL_ID, "contact-service lỗi");
    }
}
