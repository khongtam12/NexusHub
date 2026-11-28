package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.dto.chat.AttachmentKind;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.ChannelMediaStorage;
import iuh.fit.channelservice.service.MediaSource;
import iuh.fit.channelservice.util.ChannelMessageIds;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ZaloBotInboundAdapterTest {

    private static final String SENDER = "\"from\":{\"id\":\"6ede9afa66b88fe6d6a9\",\"display_name\":\"Ted\",\"is_bot\":false},"
            + "\"chat\":{\"id\":\"6ede9afa66b88fe6d6a9\",\"chat_type\":\"PRIVATE\"}";

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final ChannelMediaStorage mediaStorage = mock(ChannelMediaStorage.class);
    private final MediaSource mediaSource = mock(MediaSource.class);
    private final ZaloBotInboundAdapter adapter = new ZaloBotInboundAdapter(mediaStorage, "zdn.vn, zalo.me");

    private final TenantChannel channel = TenantChannel.builder()
            .id("channel-1")
            .tenantId("tenant-1")
            .channelType(ChannelType.ZALO_BOT)
            .config(Map.of())
            .build();

    private InboundChatMessage parse(String json) {
        when(mediaStorage.httpSource(anyString(), anyList())).thenReturn(mediaSource);
        return adapter.toMessage(channel, objectMapper.readValue(json, ZaloBotUpdate.class));
    }

    @Test
    void textMessageFromDocsIsMapped() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.text.received\",\"message\":{"
                + "\"message_id\":\"2d758cb5e222177a4e35\",\"date\":1750316131602,\"message_type\":\"CHAT_TEXT\","
                + SENDER + ",\"text\":\"Xin chào\"}}");

        assertThat(inbound.getPlatformKey()).isEqualTo(ChannelMessageIds.ZALO_BOT);
        assertThat(inbound.getExternalEventId()).isEqualTo("2d758cb5e222177a4e35");
        assertThat(inbound.getPlatformRef()).isEqualTo("2d758cb5e222177a4e35");
        assertThat(inbound.getExternalChatId()).isEqualTo("6ede9afa66b88fe6d6a9");
        assertThat(inbound.getParticipant().getGuestId()).isEqualTo("6ede9afa66b88fe6d6a9");
        assertThat(inbound.getParticipant().getDisplayName()).isEqualTo("Ted");
        assertThat(inbound.getParticipant().getContactAttributes()).containsEntry("zaloBotUserId", "6ede9afa66b88fe6d6a9");
        assertThat(inbound.getSentAt()).isEqualTo(Instant.ofEpochMilli(1750316131602L));
        assertThat(inbound.getText()).isEqualTo("Xin chào");
        assertThat(inbound.getAttachments()).isEmpty();
    }

    @Test
    void imageWithCaptionBecomesImageAttachmentAndText() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.image.received\",\"message\":{"
                + "\"message_id\":\"m-2\",\"date\":1750316135240,\"message_type\":\"CHAT_PHOTO\"," + SENDER
                + ",\"photo_url\":\"https://photo.zdn.vn/a.jpg\",\"caption\":\"Ảnh sản phẩm\"}}");

        assertThat(inbound.getText()).isEqualTo("Ảnh sản phẩm");
        assertThat(inbound.getAttachments()).hasSize(1);
        InboundAttachment attachment = inbound.getAttachments().get(0);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.IMAGE);
        assertThat(attachment.isPersist()).isTrue();
        assertThat(attachment.getSource()).isSameAs(mediaSource);
        verify(mediaStorage).httpSource(eq("https://photo.zdn.vn/a.jpg"), eq(List.of("zdn.vn", "zalo.me")));
    }

    @Test
    void fileKeepsNameAndSize() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.file.received\",\"message\":{"
                + "\"message_id\":\"m-3\",\"date\":1," + SENDER
                + ",\"file_url\":\"https://f.zdn.vn/x\",\"file_name\":\"bao-cao.pdf\",\"file_size\":284193}}");

        InboundAttachment attachment = inbound.getAttachments().get(0);
        assertThat(attachment.getKind()).isEqualTo(AttachmentKind.FILE);
        assertThat(attachment.getFileName()).isEqualTo("bao-cao.pdf");
        assertThat(attachment.getSizeHint()).isEqualTo(284193L);
        assertThat(inbound.getFallbackContent()).isEqualTo("[File]");
    }

    @Test
    void linkBecomesTextWithTitleAndUrl() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.link.received\",\"message\":{"
                + "\"message_id\":\"m-4\",\"date\":1," + SENDER
                + ",\"link_url\":\"https://shop.vn/sp\",\"title\":\"Sản phẩm A\"}}");

        assertThat(inbound.getText()).isEqualTo("Sản phẩm A\nhttps://shop.vn/sp");
        assertThat(inbound.getPayload()).containsKey("link");
    }

    @Test
    void stickerUsesStickerImage() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.sticker.received\",\"message\":{"
                + "\"message_id\":\"m-5\",\"date\":1," + SENDER
                + ",\"sticker\":\"abc\",\"sticker_url\":\"https://s.zdn.vn/st.png\"}}");

        assertThat(inbound.getAttachments().get(0).getKind()).isEqualTo(AttachmentKind.STICKER);
        assertThat(inbound.getPayload()).containsEntry("stickerId", "abc");
    }

    @Test
    void unsupportedEventFallsBackToPlaceholder() {
        InboundChatMessage inbound = parse("{\"event_name\":\"message.unsupported.received\",\"message\":{"
                + "\"message_id\":\"m-6\",\"date\":1," + SENDER + ",\"extra\":{\"x\":1}}}");

        assertThat(inbound.getText()).isNull();
        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getFallbackContent()).isEqualTo(ZaloBotInboundAdapter.UNSUPPORTED_CONTENT_PLACEHOLDER);
    }
}
