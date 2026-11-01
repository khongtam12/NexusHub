package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.FacebookService;
import iuh.fit.channelservice.service.TelegramService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

class ChatChannelSendersTest {

    private final TelegramService telegramService = Mockito.mock(TelegramService.class);
    private final FacebookService facebookService = Mockito.mock(FacebookService.class);
    private final ChatChannelSenders senders = new ChatChannelSenders(List.of(
            new TelegramChatSender(telegramService),
            new FacebookChatSender(facebookService)));

    @Test
    void timSenderTheoLoaiKenh() {
        assertThat(senders.find(ChannelType.TELEGRAM)).isPresent();
        assertThat(senders.find("TELEGRAM")).isPresent();
        assertThat(senders.find(ChannelType.FB_MESSENGER)).isPresent();
        assertThat(senders.find(ChannelType.WEB_WIDGET)).isEmpty();
        assertThat(senders.find(ChannelType.EMAIL)).isEmpty();
    }

    @Test
    void loaiKenhRongHoacLa_thiKhongCoSender() {
        assertThat(senders.find((ChannelType) null)).isEmpty();
        assertThat(senders.find((String) null)).isEmpty();
        assertThat(senders.find("")).isEmpty();
        assertThat(senders.find("telegram_viet_sai")).isEmpty();
    }

    @Test
    void haiSenderChoCungMotKenh_thiTuChoiKhoiDong() {
        assertThatThrownBy(() -> new ChatChannelSenders(List.of(
                new TelegramChatSender(telegramService), new TelegramChatSender(telegramService))))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void telegramSenderChuyenNguyenThamSoSangTelegramService() {
        ChatChannelSender sender = senders.find(ChannelType.TELEGRAM).orElseThrow();
        java.util.function.IntConsumer onPartSent = parts -> { };

        sender.sendText(null, "555", "Chào bạn", 2, onPartSent);

        verify(telegramService).sendOutboundText(any(), Mockito.eq("555"), Mockito.eq("Chào bạn"), Mockito.eq(2),
                Mockito.same(onPartSent), Mockito.isNull());
    }

    @Test
    void telegramSenderTachMessageIdReplyCungChat() {
        ChatChannelSender sender = senders.find(ChannelType.TELEGRAM).orElseThrow();

        sender.sendText(null, "555", "ok", 0, null, "555:42");

        verify(telegramService).sendOutboundText(any(), Mockito.eq("555"), Mockito.eq("ok"), Mockito.eq(0),
                Mockito.isNull(), Mockito.eq(42L));
    }

    @Test
    void telegramReplyRefKhacChatHoacHong_thiBoReply() {
        assertThat(TelegramChatSender.replyMessageIdInChat("555", "777:42")).isNull();
        assertThat(TelegramChatSender.replyMessageIdInChat("555", "555:abc")).isNull();
        assertThat(TelegramChatSender.replyMessageIdInChat("555", "42")).isNull();
        assertThat(TelegramChatSender.replyMessageIdInChat("555", null)).isNull();
        assertThat(TelegramChatSender.replyMessageIdInChat("-100", "-100:7")).isEqualTo(7L);
    }

    @Test
    void telegramSenderGuiFileQuaTelegramService() {
        ChatChannelSender sender = senders.find(ChannelType.TELEGRAM).orElseThrow();
        java.util.function.IntConsumer onSent = sent -> { };
        java.util.List<iuh.fit.channelservice.dto.event.MessageAttachmentEvent> files = java.util.List.of(
                iuh.fit.channelservice.dto.event.MessageAttachmentEvent.builder().fileUrl("https://s3/a").build());

        assertThat(sender.supportsAttachments()).isTrue();
        sender.sendAttachments(null, "555", files, 1, onSent);

        verify(telegramService).sendOutboundAttachments(any(), Mockito.eq("555"), Mockito.same(files),
                Mockito.eq(1), Mockito.same(onSent));
    }

    @Test
    void telegramSenderDongBoCamXucTheoMessageIdCungChat() {
        ChatChannelSender sender = senders.find(ChannelType.TELEGRAM).orElseThrow();

        assertThat(sender.supportsReactionSync()).isTrue();
        assertThat(sender.normalizeReaction("😂")).isEqualTo("🤣");
        sender.setReaction(null, "555", "555:42", "👍");
        sender.setReaction(null, "555", "777:43", "👍");

        verify(telegramService).sendOutboundReaction(any(), Mockito.eq("555"), Mockito.eq(42L), Mockito.eq("👍"));
        verify(telegramService, Mockito.never()).sendOutboundReaction(any(), any(), Mockito.eq(43L), any());
    }

    @Test
    void facebookSenderVanDiDuongCamXucCu() {
        assertThat(senders.find(ChannelType.FB_MESSENGER).orElseThrow().supportsReactionSync()).isFalse();
    }

    @Test
    void platformKeyCuaSender() {
        assertThat(senders.find(ChannelType.TELEGRAM).orElseThrow().platformKey()).isEqualTo("telegram");
        assertThat(senders.find(ChannelType.FB_MESSENGER).orElseThrow().platformKey()).isNull();
    }

    @Test
    void facebookSenderChuyenNguyenThamSoSangFacebookService() {
        ChatChannelSender sender = senders.find(ChannelType.FB_MESSENGER).orElseThrow();
        java.util.function.IntConsumer onPartSent = parts -> { };

        sender.sendText(null, "psid-1", "Hello", 1, onPartSent);

        verify(facebookService).sendOutboundText(any(), Mockito.eq("psid-1"), Mockito.eq("Hello"), Mockito.eq(1),
                Mockito.same(onPartSent));
    }
}
