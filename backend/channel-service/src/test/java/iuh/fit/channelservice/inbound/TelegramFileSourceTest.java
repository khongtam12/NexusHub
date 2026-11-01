package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.telegram.TelegramFileInfo;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.exception.TelegramApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TelegramFileSourceTest {

    private static final String BOT_TOKEN = "123456:AAEtestTokenValue";
    private static final long TELEGRAM_LIMIT = 20L * 1024 * 1024;

    private final TelegramApiClient telegramApiClient = mock(TelegramApiClient.class);

    @Test
    void fileKhaiBaoQuaGioiHan_thiBaoQuaLonVaKhongGoiTelegram() {
        TelegramFileSource source = new TelegramFileSource(telegramApiClient, BOT_TOKEN, "f-1",
                25L * 1024 * 1024, TELEGRAM_LIMIT);

        assertThatThrownBy(() -> source.open(50L * 1024 * 1024))
                .isInstanceOf(MediaTooLargeException.class)
                .satisfies(ex -> assertThat(((MediaTooLargeException) ex).getMaxBytes()).isEqualTo(TELEGRAM_LIMIT));
        verifyNoInteractions(telegramApiClient);
    }

    @Test
    void taiFile_dungGioiHanNhoHonGiuaTelegramVaHeThong() {
        MediaContent content = new MediaContent(new byte[] {1, 2}, "image/jpeg");
        when(telegramApiClient.getFile(BOT_TOKEN, "f-1"))
                .thenReturn(TelegramFileInfo.builder().filePath("photos/file_1.jpg").build());
        when(telegramApiClient.downloadFile(BOT_TOKEN, "photos/file_1.jpg", 1024L)).thenReturn(content);
        TelegramFileSource source = new TelegramFileSource(telegramApiClient, BOT_TOKEN, "f-1", 100L,
                TELEGRAM_LIMIT);

        assertThat(source.open(1024L)).isSameAs(content);
        verify(telegramApiClient).downloadFile(BOT_TOKEN, "photos/file_1.jpg", 1024L);
    }

    @Test
    void khongBietKichThuoc_vanTaiVoiGioiHanTelegram() {
        when(telegramApiClient.getFile(BOT_TOKEN, "f-2"))
                .thenReturn(TelegramFileInfo.builder().filePath("voice/file_2.oga").build());
        TelegramFileSource source = new TelegramFileSource(telegramApiClient, BOT_TOKEN, "f-2", null,
                TELEGRAM_LIMIT);

        source.open(50L * 1024 * 1024);

        verify(telegramApiClient).downloadFile(BOT_TOKEN, "voice/file_2.oga", TELEGRAM_LIMIT);
    }

    @Test
    void telegramKhongTraDuongDan_thiChuyenNguyenChoClientBaoLoi() {
        when(telegramApiClient.getFile(BOT_TOKEN, "f-3")).thenReturn(null);
        when(telegramApiClient.downloadFile(org.mockito.ArgumentMatchers.eq(BOT_TOKEN), isNull(),
                org.mockito.ArgumentMatchers.anyLong()))
                .thenThrow(new TelegramApiException("Telegram không trả về đường dẫn tệp", 400));
        TelegramFileSource source = new TelegramFileSource(telegramApiClient, BOT_TOKEN, "f-3", null,
                TELEGRAM_LIMIT);

        assertThatThrownBy(() -> source.open(1024L)).isInstanceOf(TelegramApiException.class);
    }
}
