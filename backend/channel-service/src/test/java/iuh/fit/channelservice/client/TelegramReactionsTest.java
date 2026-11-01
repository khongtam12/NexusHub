package iuh.fit.channelservice.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramReactionsTest {

    @Test
    void emojiTrongDanhSach_giuNguyen() {
        assertThat(TelegramReactions.normalize("👍")).isEqualTo("👍");
        assertThat(TelegramReactions.normalize("😢")).isEqualTo("😢");
        assertThat(TelegramReactions.normalize("😡")).isEqualTo("😡");
    }

    @Test
    void boKyTuBienThe() {
        assertThat(TelegramReactions.normalize("❤️")).isEqualTo("❤");
        assertThat(TelegramReactions.normalize("❤️\u200D🔥")).isEqualTo("❤\u200D🔥");
    }

    @Test
    void emojiKhongCoTrongDanhSach_thiDoiSangEmojiTuongDuong() {
        assertThat(TelegramReactions.normalize("😂")).isEqualTo("🤣");
        assertThat(TelegramReactions.normalize("😮")).isEqualTo("😱");
    }

    @Test
    void emojiLaHoacRong_thiNull() {
        assertThat(TelegramReactions.normalize("🦖")).isNull();
        assertThat(TelegramReactions.normalize(" ")).isNull();
        assertThat(TelegramReactions.normalize(null)).isNull();
    }
}
