package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.response.BrandSummary;
import iuh.fit.channelservice.dto.response.TelegramBrandSyncResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TelegramBrandSyncServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String CHANNEL_ID = "channel-1";
    private static final String TOKEN = "123:abc";
    private static final String LOGO_URL = "https://bucket.s3.amazonaws.com/logo.png";

    private final TenantChannelRepository repository = mock(TenantChannelRepository.class);
    private final WorkspaceClient workspaceClient = mock(WorkspaceClient.class);
    private final ChannelMediaStorage mediaStorage = mock(ChannelMediaStorage.class);
    private final TelegramApiClient telegram = mock(TelegramApiClient.class);
    private TelegramBrandSyncService service;

    @BeforeEach
    void setUp() {
        service = new TelegramBrandSyncService(repository, workspaceClient, mediaStorage, telegram);
    }

    private TenantChannel channel(String tenantId, ChannelType type, boolean active, String brandId) {
        Map<String, Object> config = new HashMap<>();
        config.put(TelegramService.CONFIG_BOT_TOKEN, TOKEN);
        TenantChannel channel = TenantChannel.builder()
                .id(CHANNEL_ID)
                .tenantId(tenantId)
                .channelType(type)
                .isActive(active)
                .brandId(brandId)
                .config(config)
                .build();
        when(repository.findById(CHANNEL_ID)).thenReturn(Optional.of(channel));
        return channel;
    }

    private static byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    void kenhKhacTenant_thiBaoKhongTimThay() {
        channel("other-tenant", ChannelType.TELEGRAM, true, null);

        assertThatThrownBy(() -> service.sync(TENANT, CHANNEL_ID)).isInstanceOf(ChannelNotFoundException.class);
        verifyNoInteractions(telegram, workspaceClient);
    }

    @Test
    void kenhKhongPhaiTelegram_thiTuChoi() {
        channel(TENANT, ChannelType.FB_MESSENGER, true, null);

        assertThatThrownBy(() -> service.sync(TENANT, CHANNEL_ID)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(telegram);
    }

    @Test
    void kenhDangTat_thiTuChoi() {
        channel(TENANT, ChannelType.TELEGRAM, false, null);

        assertThatThrownBy(() -> service.sync(TENANT, CHANNEL_ID)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(telegram);
    }

    @Test
    void kenhChuaGanBrand_thiDungBrandMacDinhVaDoiCaTenLanAnh() throws Exception {
        channel(TENANT, ChannelType.TELEGRAM, true, null);
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-other", "Other", null, false, false),
                new BrandSummary("b-default", "Default Brand", LOGO_URL, true, false)));
        when(mediaStorage.fetchImageAsset(any(), eq(LOGO_URL))).thenReturn(new MediaContent(png(10, 10), "image/png"));

        TelegramBrandSyncResponse result = service.sync(TENANT, CHANNEL_ID);

        assertThat(result.brandId()).isEqualTo("b-default");
        assertThat(result.nameUpdated()).isTrue();
        assertThat(result.photoUpdated()).isTrue();
        assertThat(result.errors()).isEmpty();
        verify(telegram).setMyName(TOKEN, "Default Brand");
        verify(telegram).setMyProfilePhoto(eq(TOKEN), any());
    }

    @Test
    void brandKhongCoLogo_thiChiDoiTen() {
        channel(TENANT, ChannelType.TELEGRAM, true, "b-1");
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-1", "Brand One", " ", false, false)));

        TelegramBrandSyncResponse result = service.sync(TENANT, CHANNEL_ID);

        assertThat(result.nameUpdated()).isTrue();
        assertThat(result.photoUpdated()).isFalse();
        assertThat(result.photoSkippedReason()).isEqualTo(TelegramBrandSyncService.SKIP_NO_LOGO);
        verify(telegram, never()).setMyProfilePhoto(anyString(), any());
        verifyNoInteractions(mediaStorage);
    }

    @Test
    void tenQuaDai_thiCatCon64KyTu() {
        channel(TENANT, ChannelType.TELEGRAM, true, "b-1");
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-1", "x".repeat(80), null, false, true)));

        service.sync(TENANT, CHANNEL_ID);

        verify(telegram).setMyName(TOKEN, "x".repeat(64));
    }

    @Test
    void doiTenLoiNhungAnhThanhCong_thiTraKetQuaTungPhan() throws Exception {
        channel(TENANT, ChannelType.TELEGRAM, true, "b-1");
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-1", "Brand One", LOGO_URL, false, false)));
        when(mediaStorage.fetchImageAsset(any(), eq(LOGO_URL))).thenReturn(new MediaContent(png(10, 10), "image/png"));
        doThrow(new TelegramApiException("Telegram từ chối yêu cầu setMyName: Too Many Requests", 429))
                .when(telegram).setMyName(anyString(), anyString());

        TelegramBrandSyncResponse result = service.sync(TENANT, CHANNEL_ID);

        assertThat(result.nameUpdated()).isFalse();
        assertThat(result.photoUpdated()).isTrue();
        assertThat(result.errors()).singleElement().asString().contains("Too Many Requests");
    }

    @Test
    void logoOHostKhongDuocPhep_thiBaoLoiAnhVaKhongGoiTelegram() {
        channel(TENANT, ChannelType.TELEGRAM, true, "b-1");
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-1", "Brand One", "http://169.254.169.254/logo.png", false, false)));
        when(mediaStorage.fetchImageAsset(any(), anyString())).thenThrow(new MediaTransferException("Host không được phép", (Integer) null));

        TelegramBrandSyncResponse result = service.sync(TENANT, CHANNEL_ID);

        assertThat(result.nameUpdated()).isTrue();
        assertThat(result.photoUpdated()).isFalse();
        assertThat(result.errors()).singleElement().asString().contains("Host không được phép");
        verify(telegram, never()).setMyProfilePhoto(anyString(), any());
    }

    @Test
    void khongTimThayBrand_thiBaoLoi() {
        channel(TENANT, ChannelType.TELEGRAM, true, "missing");
        when(workspaceClient.listBrands(TENANT, true)).thenReturn(List.of(
                new BrandSummary("b-1", "Brand One", null, true, false)));

        assertThatThrownBy(() -> service.sync(TENANT, CHANNEL_ID)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(telegram);
    }

    @Test
    void toJpeg_anhLon_thiThuNhoVeKhungVuong1024() throws Exception {
        byte[] jpeg = TelegramBrandSyncService.toJpeg(png(2048, 1024));

        assertThat(jpeg[0]).isEqualTo((byte) 0xFF);
        assertThat(jpeg[1]).isEqualTo((byte) 0xD8);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(jpeg));
        assertThat(decoded.getWidth()).isEqualTo(1024);
        assertThat(decoded.getHeight()).isEqualTo(1024);
    }

    @Test
    void toJpeg_logoNhoKhongVuong_thiPhongToVaoKhungVuong512() throws Exception {
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(TelegramBrandSyncService.toJpeg(png(183, 118))));

        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
    }

    @Test
    void toJpeg_dinhDangKhongHoTro_thiBaoLoiRoRang() {
        assertThatThrownBy(() -> TelegramBrandSyncService.toJpeg(new byte[] {1, 2, 3}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PNG hoặc JPG");
    }
}
