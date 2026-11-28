package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ZaloBotService;
import iuh.fit.channelservice.util.SecretCipher;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ZaloBotChannelHandlerTest {

    private static final String TOKEN = "1:abc";

    private final TenantChannelRepository repository = mock(TenantChannelRepository.class);
    private final ZaloBotService service = mock(ZaloBotService.class);
    private final SecretCipher secretCipher = mock(SecretCipher.class);
    private final ChannelCleanupTaskRepository cleanupRepository = mock(ChannelCleanupTaskRepository.class);
    private final ZaloBotChannelHandler handler = new ZaloBotChannelHandler(repository, service, secretCipher,
            cleanupRepository);

    private TenantChannel channel(boolean active) {
        Map<String, Object> config = new HashMap<>();
        config.put(ZaloBotService.CONFIG_BOT_TOKEN, TOKEN);
        config.put(ZaloBotService.CONFIG_BOT_NAME, "Bot nexushub");
        return TenantChannel.builder().id("channel-1").tenantId("tenant-1").channelType(ChannelType.ZALO_BOT)
                .isActive(active).config(config).build();
    }

    @Test
    void createRequiresToken() {
        assertThatThrownBy(() -> handler.validateAndNormalize(
                ChannelOperation.forCreate(ChannelType.ZALO_BOT, new HashMap<>())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tokenAlreadyConnectedElsewhereIsRejected() {
        when(secretCipher.fingerprint(TOKEN)).thenReturn("fp");
        when(repository.findFirstByIdentityFingerprint(ChannelType.ZALO_BOT.name(), "fp"))
                .thenReturn(Optional.of(TenantChannel.builder().id("other").tenantId("tenant-2").build()));

        assertThatThrownBy(() -> handler.validateAndNormalize(ChannelOperation.forCreate(ChannelType.ZALO_BOT,
                new HashMap<>(Map.of(ZaloBotService.CONFIG_BOT_TOKEN, TOKEN)))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("đã được kết nối");
    }

    @Test
    void afterCreatedRegistersWebhookAndRequestsResave() {
        ChannelOperation op = ChannelOperation.forCreate(ChannelType.ZALO_BOT, new HashMap<>());
        TenantChannel channel = channel(true);
        TenantChannel saved = channel(true);
        op.setChannel(channel);
        when(repository.save(channel)).thenReturn(saved);

        handler.afterCreated(op);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(service, repository);
        order.verify(service).ensureWebhookSecret(channel);
        order.verify(repository).save(channel);
        order.verify(service).registerWebhook(saved);
        assertThat(op.getChannel()).isSameAs(saved);
        assertThat(op.isResaveRequested()).isTrue();
    }

    @Test
    void changingTokenKeepsWebhookSecret() {
        when(service.isConfigured(any())).thenReturn(true);
        TenantChannel channel = channel(true);
        channel.getConfig().put(ZaloBotService.CONFIG_WEBHOOK_SECRET, "secret-1");
        Map<String, Object> previous = new HashMap<>(channel.getConfig());
        channel.getConfig().put(ZaloBotService.CONFIG_BOT_TOKEN, "2:new");

        handler.beforeUpdateSave(ChannelOperation.forUpdate(channel, channel.getConfig(), previous, true));

        assertThat(channel.getConfig()).containsEntry(ZaloBotService.CONFIG_WEBHOOK_SECRET, "secret-1");
        verify(service).registerWebhook(channel);
    }

    @Test
    void toggleOffRemovesWebhookAndToggleOnRegistersIt() {
        when(service.isConfigured(any())).thenReturn(true);
        TenantChannel active = channel(true);
        TenantChannel paused = channel(false);

        handler.beforeToggleSave(ChannelOperation.forExisting(active, false));
        handler.beforeToggleSave(ChannelOperation.forExisting(paused, true));

        verify(service).unregisterWebhook(active);
        verify(service).registerWebhook(paused);
    }

    @Test
    void failedWebhookRemovalOnDeleteIsQueuedForRetry() {
        TenantChannel channel = channel(true);
        when(service.unregisterWebhook(channel)).thenReturn(false);
        when(service.botTokenOf(channel)).thenReturn(TOKEN);

        handler.beforeDeleteSave(ChannelOperation.forExisting(channel, false));

        ArgumentCaptor<ChannelCleanupTask> task = ArgumentCaptor.forClass(ChannelCleanupTask.class);
        verify(cleanupRepository).save(task.capture());
        assertThat(task.getValue().getChannelType()).isEqualTo(ChannelType.ZALO_BOT);
        assertThat(task.getValue().getCredential()).isEqualTo(TOKEN);
    }

    @Test
    void successfulWebhookRemovalOnDeleteQueuesNothing() {
        TenantChannel channel = channel(true);
        when(service.unregisterWebhook(channel)).thenReturn(true);

        handler.beforeDeleteSave(ChannelOperation.forExisting(channel, false));

        verify(cleanupRepository, never()).save(any());
    }
}
