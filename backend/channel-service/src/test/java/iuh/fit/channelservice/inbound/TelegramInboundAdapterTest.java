package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramInboundAdapterTest {

    private final TelegramInboundAdapter adapter = new TelegramInboundAdapter();

    private final TenantChannel channel = TenantChannel.builder()
            .id("channel-1")
            .tenantId("tenant-1")
            .channelType(ChannelType.TELEGRAM)
            .build();

    private TelegramUpdate update(TelegramMessage.TelegramMessageBuilder message) {
        return TelegramUpdate.builder().updateId(42L).message(message.build()).build();
    }

    private TelegramMessage.TelegramMessageBuilder message() {
        return TelegramMessage.builder()
                .messageId(10L)
                .from(TelegramUser.builder().id(555L).firstName("Lan").lastName("Nguyễn")
                        .username("lan_ng").languageCode("vi").build())
                .chat(TelegramChat.builder().id(777L).type("private").build());
    }

    @Test
    void tinChu_raMoHinhChung() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("chào shop")));

        assertThat(inbound.getChannel()).isSameAs(channel);
        assertThat(inbound.getPlatformKey()).isEqualTo("telegram");
        assertThat(inbound.getExternalEventId()).isEqualTo("42");
        assertThat(inbound.getExternalChatId()).isEqualTo("777");
        assertThat(inbound.getPlatformRef()).isEqualTo("777:10");
        assertThat(inbound.getText()).isEqualTo("chào shop");
        assertThat(inbound.getFallbackContent()).isEqualTo("[Loại tin nhắn chưa hỗ trợ]");
        assertThat(inbound.getAttachments()).isEmpty();
        assertThat(inbound.getPayload())
                .containsEntry("source", "telegram")
                .containsEntry("channelId", "channel-1")
                .containsEntry("chatId", "777")
                .containsEntry("telegramMessageId", 10L);
    }

    @Test
    void nguoiGui_raParticipantVaThuocTinhContact() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("hi")));

        assertThat(inbound.getParticipant().getExternalUserId()).isEqualTo("555");
        assertThat(inbound.getParticipant().getGuestId()).isEqualTo("555");
        assertThat(inbound.getParticipant().getDisplayName()).isEqualTo("Lan Nguyễn");
        assertThat(inbound.getParticipant().getContactAttributes())
                .containsEntry("telegramUserId", "555")
                .containsEntry("telegramUsername", "lan_ng")
                .containsEntry("telegramLanguageCode", "vi");
    }

    @Test
    void khongCoText_thiDungCaption() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().caption("ảnh sản phẩm")));

        assertThat(inbound.getText()).isEqualTo("ảnh sản phẩm");
    }

    @Test
    void khongCoTextVaCaption_thiTextRong() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message()));

        assertThat(inbound.getText()).isNull();
    }

    @Test
    void tinReply_thiCoRefTinGocCungChat() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().text("ok")
                .replyToMessage(TelegramMessage.builder().messageId(5L).build())));

        assertThat(inbound.getReplyToPlatformRef()).isEqualTo("777:5");
    }

    @Test
    void tinKhongReply_thiKhongCoRefTinGoc() {
        assertThat(adapter.toMessage(channel, update(message().text("ok"))).getReplyToPlatformRef()).isNull();
    }

    @Test
    void khongCoChat_thiChatIdLaUserId() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().chat(null).text("hi")));

        assertThat(inbound.getExternalChatId()).isEqualTo("555");
        assertThat(inbound.getPlatformRef()).isEqualTo("555:10");
    }

    @Test
    void khongCoMessageId_thiKhongCoPlatformRef() {
        InboundChatMessage inbound = adapter.toMessage(channel, update(message().messageId(null).text("hi")));

        assertThat(inbound.getPlatformRef()).isNull();
        assertThat(inbound.getPayload()).doesNotContainKey("telegramMessageId");
    }

    @Test
    void khongCoUpdateId_thiKhongCoKhoaChongTrung() {
        InboundChatMessage inbound = adapter.toMessage(channel,
                TelegramUpdate.builder().message(message().text("hi").build()).build());

        assertThat(inbound.getExternalEventId()).isNull();
    }

    @Test
    void tenHienThi_theoThuTuUuTien() {
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).firstName(" Lan ").build()))
                .isEqualTo("Lan");
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).username("lan_ng").build()))
                .isEqualTo("lan_ng");
        assertThat(TelegramInboundAdapter.displayNameOf(TelegramUser.builder().id(1L).build()))
                .isEqualTo("Khách vãng lai");
    }
}
