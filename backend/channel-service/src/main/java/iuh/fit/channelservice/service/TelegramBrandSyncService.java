package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.response.BrandSummary;
import iuh.fit.channelservice.dto.response.TelegramBrandSyncResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class TelegramBrandSyncService {

    static final int MAX_NAME_LENGTH = 64;
    static final int MIN_PHOTO_SIDE = 512;
    static final int MAX_PHOTO_SIDE = 1024;
    static final String SKIP_NO_LOGO = "NO_LOGO";

    private final TenantChannelRepository channelRepository;
    private final WorkspaceClient workspaceClient;
    private final ChannelMediaStorage mediaStorage;
    private final TelegramApiClient telegramApiClient;

    public TelegramBrandSyncResponse sync(String tenantId, String channelId) {
        TenantChannel channel = requireTelegramChannel(tenantId, channelId);
        String botToken = botToken(channel);
        BrandSummary brand = resolveBrand(tenantId, channel.getBrandId());

        List<String> errors = new ArrayList<>();
        boolean nameUpdated = false;
        try {
            telegramApiClient.setMyName(botToken, truncate(brand.name()));
            nameUpdated = true;
        } catch (RuntimeException ex) {
            errors.add("Không đổi được tên bot: " + ex.getMessage());
        }

        boolean photoUpdated = false;
        String skipped = null;
        if (brand.logoUrl() == null || brand.logoUrl().isBlank()) {
            skipped = SKIP_NO_LOGO;
        } else {
            try {
                MediaContent logo = mediaStorage.fetchImageAsset(channel.getTenantId(), brand.logoUrl());
                telegramApiClient.setMyProfilePhoto(botToken, toJpeg(logo.bytes()));
                photoUpdated = true;
            } catch (RuntimeException ex) {
                errors.add("Không đổi được ảnh bot: " + ex.getMessage());
            }
        }

        log.info("Synced brand {} to Telegram channel {}: nameUpdated={} photoUpdated={} errors={}",
                brand.id(), channel.getId(), nameUpdated, photoUpdated, errors.size());
        return new TelegramBrandSyncResponse(brand.id(), brand.name(), nameUpdated, photoUpdated, skipped, errors);
    }

    private TenantChannel requireTelegramChannel(String tenantId, String channelId) {
        TenantChannel channel = channelRepository.findById(channelId)
                .filter(c -> tenantId != null && tenantId.equals(c.getTenantId()))
                .orElseThrow(() -> new ChannelNotFoundException("Không tìm thấy kênh với ID: " + channelId));
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            throw new IllegalArgumentException("Chỉ đồng bộ brand được với kênh Telegram");
        }
        if (!channel.isActive()) {
            throw new IllegalStateException("Kênh Telegram đang tắt, bật kênh trước khi đồng bộ");
        }
        return channel;
    }

    private static String botToken(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        Object token = config != null ? config.get(TelegramService.CONFIG_BOT_TOKEN) : null;
        if (token == null || String.valueOf(token).isBlank()) {
            throw new IllegalStateException("Kênh Telegram chưa được cấu hình bot token");
        }
        return String.valueOf(token);
    }

    private BrandSummary resolveBrand(String tenantId, String brandId) {
        List<BrandSummary> brands = workspaceClient.listBrands(tenantId, true);
        return brands.stream()
                .filter(b -> brandId != null && !brandId.isBlank() ? brandId.equals(b.id()) : b.isDefault())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy brand của kênh"));
    }

    private static String truncate(String name) {
        String value = name == null ? "" : name.trim();
        return value.length() > MAX_NAME_LENGTH ? value.substring(0, MAX_NAME_LENGTH) : value;
    }

    static byte[] toJpeg(byte[] source) {
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(source));
        } catch (IOException ex) {
            throw new IllegalArgumentException("Không đọc được ảnh logo", ex);
        }
        if (image == null) {
            throw new IllegalArgumentException("Định dạng logo không hỗ trợ, hãy dùng PNG hoặc JPG");
        }
        int longest = Math.max(image.getWidth(), image.getHeight());
        int side = Math.max(MIN_PHOTO_SIDE, Math.min(MAX_PHOTO_SIDE, longest));
        double scale = (double) side / longest;
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage rgb = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, side, side);
            g.drawImage(image, (side - width) / 2, (side - height) / 2, width, height, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(rgb, "jpg", out)) {
                throw new IllegalStateException("Không chuyển được logo sang JPEG");
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Không chuyển được logo sang JPEG", ex);
        }
        return out.toByteArray();
    }
}
