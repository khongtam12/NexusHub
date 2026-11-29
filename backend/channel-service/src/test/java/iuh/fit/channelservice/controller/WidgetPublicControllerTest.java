package iuh.fit.channelservice.controller;

import java.util.Map;
import iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.TenantStatusGuard;
import iuh.fit.channelservice.service.WidgetPublicService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WidgetPublicControllerTest {

    private static final String CHANNEL_ID = "channel-1";
    private static final String TENANT_ID = "tenant-1";

    @Mock
    private ChannelService channelService;
    @Mock
    private WidgetPublicService widgetPublicService;
    @Mock
    private TenantStatusGuard tenantStatusGuard;

    private WidgetPublicController controller() {
        return new WidgetPublicController(channelService, widgetPublicService, tenantStatusGuard);
    }

    private ChannelStatusResponse sendableStatus() {
        return ChannelStatusResponse.builder()
                .channelId(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType("WEB_WIDGET")
                .status("ACTIVE")
                .canSend(true)
                .build();
    }

    private ChannelResponse widgetChannel() {
        return ChannelResponse.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.WEB_WIDGET)
                .displayName("Kênh")
                .build();
    }

    @Test
    void tenantBiKhoaTraVeCungLoiVoiKenhKhongTonTai() {
        when(channelService.getChannelStatus(CHANNEL_ID)).thenReturn(sendableStatus());
        when(channelService.getChannelById(CHANNEL_ID)).thenReturn(widgetChannel());
        when(tenantStatusGuard.isTenantActive(TENANT_ID)).thenReturn(false);

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo("Kênh kết nối web Widget không tồn tại");
    }

    @Test
    void tenantActiveTraVeConfigBinhThuong() {
        ChannelResponse channel = widgetChannel();
        when(channelService.getChannelStatus(CHANNEL_ID)).thenReturn(sendableStatus());
        when(channelService.getChannelById(CHANNEL_ID)).thenReturn(channel);
        when(tenantStatusGuard.isTenantActive(TENANT_ID)).thenReturn(true);

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(channel);
    }

    @Test
    void configKemTrangThaiNgoaiGio() {
        ChannelResponse channel = widgetChannel();
        when(channelService.getChannelStatus(CHANNEL_ID)).thenReturn(sendableStatus());
        when(channelService.getChannelById(CHANNEL_ID)).thenReturn(channel);
        when(tenantStatusGuard.isTenantActive(TENANT_ID)).thenReturn(true);
        iuh.fit.channelservice.dto.response.WidgetAvailability availability =
                new iuh.fit.channelservice.dto.response.WidgetAvailability(true, "Ngoài giờ");
        when(widgetPublicService.availability(TENANT_ID, CHANNEL_ID)).thenReturn(availability);

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((ChannelResponse) response.getBody()).getAvailability()).isSameAs(availability);
    }

    @Test
    void kenhKhongGuiDuocKhongChamToiTenantStatusGuard() {
        when(channelService.getChannelStatus(CHANNEL_ID)).thenReturn(ChannelStatusResponse.builder()
                .channelId(CHANNEL_ID)
                .status("PAUSED")
                .canSend(false)
                .reason("Channel is paused")
                .build());

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo("Channel is paused");
        verify(tenantStatusGuard, never()).isTenantActive(any());
    }

    private void activeWidget(Map<String, Object> config) {
        when(channelService.getChannelStatus(CHANNEL_ID)).thenReturn(sendableStatus());
        when(channelService.getChannelById(CHANNEL_ID)).thenReturn(ChannelResponse.builder()
                .id(CHANNEL_ID)
                .tenantId(TENANT_ID)
                .channelType(ChannelType.WEB_WIDGET)
                .config(config)
                .build());
        when(tenantStatusGuard.isTenantActive(TENANT_ID)).thenReturn(true);
    }

    @Test
    void configIsForbiddenOnADomainThatIsNotListed() {
        activeWidget(Map.of("enforceDomain", true, "domain", "shop.example.com"));

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, "https://evil.test");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void configIsServedOnAListedDomain() {
        activeWidget(Map.of("enforceDomain", true, "domain", "shop.example.com"));

        ResponseEntity<?> response = controller().getWidgetConfig(CHANNEL_ID, "https://shop.example.com");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void messagesAreNotProcessedFromABlockedOrigin() {
        WidgetMessageRequest request = new WidgetMessageRequest();
        request.setChannelId(CHANNEL_ID);
        when(widgetPublicService.isOriginAllowed(CHANNEL_ID, "https://evil.test")).thenReturn(false);

        ResponseEntity<?> response = controller().receiveWidgetMessage(request, "https://evil.test");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(widgetPublicService, never()).processWidgetMessage(request);
    }

    @Test
    void historyIsNotReadFromABlockedOrigin() {
        when(widgetPublicService.isOriginAllowed(CHANNEL_ID, "https://evil.test")).thenReturn(false);

        ResponseEntity<?> response = controller().getWidgetMessages(CHANNEL_ID, "guest-1", null, null, "https://evil.test", null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(widgetPublicService, never()).getWidgetMessages(CHANNEL_ID, "guest-1", null, null);
    }

    @Test
    void uploadUrlIsNotIssuedToABlockedOrigin() {
        WidgetPresignedUrlRequest request = new WidgetPresignedUrlRequest();
        request.setChannelId(CHANNEL_ID);
        when(widgetPublicService.isOriginAllowed(CHANNEL_ID, "https://evil.test")).thenReturn(false);

        ResponseEntity<?> response = controller().getWidgetPresignedUrl(request, "https://evil.test");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(widgetPublicService, never()).generateWidgetPresignedUrl(request);
    }
}
