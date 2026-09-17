package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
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
    private final ChatChannelSenders senders = new ChatChannelSenders(List.of(new TelegramChatSender(telegramService)));

    @Test
    void timSenderTheoLoaiKenh() {
        assertThat(senders.find(ChannelType.TELEGRAM)).isPresent();
        assertThat(senders.find("TELEGRAM")).isPresent();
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
                Mockito.same(onPartSent));
    }
}
