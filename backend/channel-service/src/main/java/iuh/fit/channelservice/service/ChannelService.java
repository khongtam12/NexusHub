package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.request.CreateChannelRequest;
import iuh.fit.channelservice.dto.request.UpdateChannelRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.mapper.ChannelMapper;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.WorkspaceClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelService {
    private final TenantChannelRepository tenantChannelRepository;
    private final ChannelMapper channelMapper;
    private final WorkspaceClient workspaceClient;
    private final ConversationClient conversationClient;
    private final TelegramService telegramService;

    @Transactional
    public ChannelResponse createChannel(CreateChannelRequest request) {
        Map<String, Object> config = request.getConfig() != null ? new HashMap<>(request.getConfig()) : new HashMap<>();
        if (request.getDomain() != null) config.put("domain", request.getDomain());
        if (request.getTargetInboxId() != null) config.put("targetInboxId", request.getTargetInboxId());

        TenantChannel tenantChannel = TenantChannel.builder()
                .tenantId(request.getTenantId())
                .channelType(request.getChannelType())
                .displayName(request.getDisplayName())
                .config(config)
                .isActive(true)
                .build();

        TenantChannel savedTenantChannel = tenantChannelRepository.save(tenantChannel);
        String channelId = savedTenantChannel.getId();

        try {
            // STEP 2 (T2): Gọi workspace-service để lưu TẤT CẢ các Domain vào tenant_domain (isVerified = true)
            String domainInput = request.getDomain();
            if (domainInput == null && config.get("domain") != null) {
                domainInput = String.valueOf(config.get("domain"));
            }

            if (domainInput != null && !domainInput.isBlank()) {
                String[] domains = domainInput.split(",");
                for (String rawDomain : domains) {
                    String cleanDomain = rawDomain.trim();
                    if (!cleanDomain.isEmpty()) {
                        log.info("Saga Step 2: Registering domain={} for tenantId={}", cleanDomain, request.getTenantId());
                        workspaceClient.registerVerifiedDomain(request.getTenantId(), cleanDomain);
                    }
                }
            }

            // STEP 3 (T3): Gọi conversation-service để lưu Mapping (inbox_id, channel_id)
            String targetInboxId = request.getTargetInboxId();
            if (targetInboxId == null && config.get("targetInboxId") != null) {
                targetInboxId = String.valueOf(config.get("targetInboxId"));
            }

            if (targetInboxId != null && !targetInboxId.isBlank()) {
                log.info("Saga Step 3: Mapping channelId={} to inboxId={}", channelId, targetInboxId);
                conversationClient.mapChannelToInbox(request.getTenantId(), targetInboxId, channelId);
            }

            // STEP 4 (T4): Kênh Telegram cần đăng ký webhook với Bot API. Token sai thì
            // bước này ném lỗi và saga rollback, tránh để lại kênh chết trong DB.
            if (savedTenantChannel.getChannelType() == ChannelType.TELEGRAM) {
                log.info("Saga Step 4: Registering Telegram webhook for channelId={}", channelId);
                telegramService.registerWebhook(savedTenantChannel);
                savedTenantChannel = tenantChannelRepository.save(savedTenantChannel);
            }

            return channelMapper.toChannelResponse(savedTenantChannel);

        } catch (Exception ex) {
            log.error("❌ Saga Transaction Failed at Step 2/3! Initiating Rollback for channelId={}", channelId, ex);

            // 🛡️ COMPENSATING ACTION (C1): Hoàn tác xóa Kênh vừa tạo dở khỏi DB 1
            try {
                tenantChannelRepository.deleteById(channelId);
                log.info("✅ Successfully executed Compensating Action C1: Deleted channelId={}", channelId);
            } catch (Exception undoEx) {
                log.error("Critical Failure executing Compensating Action C1 for channelId={}", channelId, undoEx);
            }

            throw new RuntimeException("Tạo kênh thất bại: " + ex.getMessage());
        }
    }
    public List<ChannelResponse> getChannelsByTennant(String tennantId){
        return tenantChannelRepository.findByTenantId(tennantId)
                .stream()
                .map(channel->channelMapper.toChannelResponse(channel))
                .collect(Collectors.toList());

    }
    public ChannelResponse getChannelById(String identifier) {
        return tenantChannelRepository.findById(identifier)
                .map(channelMapper::toChannelResponse)
                .orElseGet(() -> {
                    String tenantId = identifier;
                    try {
                        String fetchedTenantId = workspaceClient.getTenantIdByAppId(identifier);
                        if (fetchedTenantId != null && !fetchedTenantId.isBlank()) {
                            tenantId = fetchedTenantId;
                        }
                    } catch (Exception e) {
                        log.warn("Could not fetch tenantId for appId={}: {}", identifier, e.getMessage());
                    }

                    // Nhánh này phục vụ widget nhúng (tra theo appId của tenant). Không lọc
                    // theo loại kênh thì tenant có kênh Telegram sẽ bị trả về kênh Telegram
                    // kèm token qua endpoint public của widget.
                    return tenantChannelRepository.findByTenantId(tenantId)
                            .stream()
                            .filter(channel -> channel.getChannelType() == ChannelType.WEB_WIDGET)
                            .findFirst()
                            .map(channelMapper::toChannelResponse)
                            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID hoặc AppID: " + identifier));
                });
    }
    @Transactional
    public ChannelResponse updateChannel(String id, UpdateChannelRequest request){
        TenantChannel channel=tenantChannelRepository.findById(id)
                .orElseThrow(()-> new IllegalArgumentException("Không tìm thấy kênh với ID:"+id));
        if(request.getDisplayName() != null){
            channel.setDisplayName(request.getDisplayName());
        }

        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig()) : new HashMap<>();
        String previousBotToken = configString(config, TelegramService.CONFIG_BOT_TOKEN);
        if(request.getConfig() != null){
            Map<String, Object> incoming = new HashMap<>(request.getConfig());
            // ChannelMapper không trả botToken thật ra ngoài; nếu client gửi ngược lại
            // chuỗi đã mask thì bỏ qua, tránh ghi đè token thật bằng dấu sao.
            Object incomingToken = incoming.get(TelegramService.CONFIG_BOT_TOKEN);
            if (incomingToken != null && String.valueOf(incomingToken).contains(ChannelMapper.MASK)) {
                incoming.remove(TelegramService.CONFIG_BOT_TOKEN);
            }
            config.putAll(incoming);
        }

        if (request.getDomain() != null) {
            config.put("domain", request.getDomain());
            String domainInput = request.getDomain();
            if (!domainInput.isBlank()) {
                String[] domains = domainInput.split(",");
                for (String rawDomain : domains) {
                    String cleanDomain = rawDomain.trim();
                    if (!cleanDomain.isEmpty()) {
                        try {
                            workspaceClient.registerVerifiedDomain(channel.getTenantId(), cleanDomain);
                        } catch (Exception e) {
                            log.warn("Could not register domain {} on update: {}", cleanDomain, e.getMessage());
                        }
                    }
                }
            }
        }

        if (request.getTargetInboxId() != null) {
            config.put("targetInboxId", request.getTargetInboxId());
            if (!request.getTargetInboxId().isBlank()) {
                try {
                    conversationClient.mapChannelToInbox(channel.getTenantId(), request.getTargetInboxId(), channel.getId());
                } catch (Exception e) {
                    log.warn("Could not map channel {} to inbox {}: {}", channel.getId(), request.getTargetInboxId(), e.getMessage());
                }
            }
        }

        channel.setConfig(config);

        if(request.getIsActive() != null){
            channel.setActive(request.getIsActive());
        }

        // Đổi token nghĩa là đổi bot: phải đăng ký lại webhook thì tin nhắn mới về
        // đúng kênh này. Token mới sai -> ném lỗi, không lưu cấu hình hỏng.
        if (channel.getChannelType() == ChannelType.TELEGRAM) {
            String newBotToken = configString(config, TelegramService.CONFIG_BOT_TOKEN);
            if (newBotToken != null && !newBotToken.isBlank() && !newBotToken.equals(previousBotToken)) {
                telegramService.registerWebhook(channel);
            }
        }

        TenantChannel savedTenantChannel=tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(savedTenantChannel);
    }

    private String configString(Map<String, Object> config, String key) {
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value) : null;
    }
    @Transactional
    public ChannelResponse toggleChannelStatus(String id) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID: " + id));
        boolean nowActive = !channel.isActive();
        channel.setActive(nowActive);

        // Tắt kênh mà vẫn để webhook thì Telegram cứ gửi tin về rồi bị từ chối: tin
        // nhắn của khách mất lặng lẽ, log thì đầy lỗi. Tắt là gỡ hẳn webhook, bật lại
        // thì đăng ký lại.
        if (channel.getChannelType() == ChannelType.TELEGRAM && telegramService.isConfigured(channel)) {
            if (nowActive) {
                telegramService.registerWebhook(channel);
            } else {
                telegramService.unregisterWebhook(channel);
            }
        }

        TenantChannel updated = tenantChannelRepository.save(channel);
        return channelMapper.toChannelResponse(updated);
    }

    /**
     * Đăng ký lại webhook và trả về trạng thái kết nối. Dùng khi URL công khai đổi
     * (tunnel dev đổi địa chỉ, đổi domain) hoặc khi kênh được tạo lúc chưa cấu hình
     * URL - những trường hợp mà token không đổi nên updateChannel không đụng tới.
     */
    @Transactional
    public TelegramConnectionResponse reconnectTelegram(String id) {
        TenantChannel channel = telegramService.requireTelegramChannel(id);
        TelegramConnectionResponse status = telegramService.reconnect(channel);
        tenantChannelRepository.save(channel);
        return status;
    }

    /** Chỉ hỏi trạng thái, không thay đổi gì. */
    public TelegramConnectionResponse getTelegramConnection(String id) {
        return telegramService.describeConnection(telegramService.requireTelegramChannel(id));
    }
    @Transactional
    public void deleteChannel(String id) {
        TenantChannel channel = tenantChannelRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh với ID: " + id));

        // Gỡ webhook trước khi xoá, nếu không Telegram vẫn đẩy tin về một channelId
        // đã biến mất.
        if (channel.getChannelType() == ChannelType.TELEGRAM) {
            telegramService.unregisterWebhook(channel);
        }

        tenantChannelRepository.delete(channel);
    }

}
