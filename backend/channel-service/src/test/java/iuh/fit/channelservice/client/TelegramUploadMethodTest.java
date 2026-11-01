package iuh.fit.channelservice.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramUploadMethodTest {

    private static final long SMALL = 1024;

    @Test
    void chonMethodTheoMime() {
        assertThat(TelegramUploadMethod.of("image/png", SMALL)).isEqualTo(TelegramUploadMethod.PHOTO);
        assertThat(TelegramUploadMethod.of("image/jpeg", SMALL)).isEqualTo(TelegramUploadMethod.PHOTO);
        assertThat(TelegramUploadMethod.of("image/gif", SMALL)).isEqualTo(TelegramUploadMethod.ANIMATION);
        assertThat(TelegramUploadMethod.of("video/mp4", SMALL)).isEqualTo(TelegramUploadMethod.VIDEO);
        assertThat(TelegramUploadMethod.of("audio/ogg", SMALL)).isEqualTo(TelegramUploadMethod.VOICE);
        assertThat(TelegramUploadMethod.of("audio/mpeg", SMALL)).isEqualTo(TelegramUploadMethod.AUDIO);
        assertThat(TelegramUploadMethod.of("audio/mp4", SMALL)).isEqualTo(TelegramUploadMethod.AUDIO);
        assertThat(TelegramUploadMethod.of("audio/x-m4a", SMALL)).isEqualTo(TelegramUploadMethod.AUDIO);
        assertThat(TelegramUploadMethod.of("application/pdf", SMALL)).isEqualTo(TelegramUploadMethod.DOCUMENT);
        assertThat(TelegramUploadMethod.of(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", SMALL))
                .isEqualTo(TelegramUploadMethod.DOCUMENT);
        assertThat(TelegramUploadMethod.of("video/quicktime", SMALL)).isEqualTo(TelegramUploadMethod.DOCUMENT);
        assertThat(TelegramUploadMethod.of(null, SMALL)).isEqualTo(TelegramUploadMethod.DOCUMENT);
    }

    @Test
    void anhLonHon10Mb_thiGuiDangDocument() {
        assertThat(TelegramUploadMethod.of("image/png", TelegramUploadMethod.MAX_PHOTO_BYTES))
                .isEqualTo(TelegramUploadMethod.PHOTO);
        assertThat(TelegramUploadMethod.of("image/png", TelegramUploadMethod.MAX_PHOTO_BYTES + 1))
                .isEqualTo(TelegramUploadMethod.DOCUMENT);
    }

    @Test
    void methodVaTruongDungTenTelegram() {
        assertThat(TelegramUploadMethod.PHOTO.method()).isEqualTo("sendPhoto");
        assertThat(TelegramUploadMethod.PHOTO.field()).isEqualTo("photo");
        assertThat(TelegramUploadMethod.DOCUMENT.method()).isEqualTo("sendDocument");
        assertThat(TelegramUploadMethod.DOCUMENT.field()).isEqualTo("document");
    }
}
