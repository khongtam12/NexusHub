package iuh.fit.channelservice.util;

import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.exception.FacebookApiException;
import iuh.fit.channelservice.exception.TelegramApiException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import static org.assertj.core.api.Assertions.assertThat;

class FailureClassifierTest {

    @Test
    void telegramTuChoiRoRang_laLoiVinhVien() {
        for (int code : new int[] {400, 401, 403, 404}) {
            assertThat(FailureClassifier.isPermanentFailure(new TelegramApiException("x", code)))
                    .as("mã %d", code)
                    .isTrue();
        }
    }

    @Test
    void telegramQuaTaiHoacHongHoacMatMang_laLoiTamThoi() {
        assertThat(FailureClassifier.isPermanentFailure(new TelegramApiException("x", 429, 5))).isFalse();
        assertThat(FailureClassifier.isPermanentFailure(new TelegramApiException("x", 502))).isFalse();
        assertThat(FailureClassifier.isPermanentFailure(new TelegramApiException("x", (Integer) null))).isFalse();
    }

    @Test
    void loiTelegramBocTrongExceptionKhac_vanNhanRa() {
        assertThat(FailureClassifier.isPermanentFailure(
                new RuntimeException("bọc ngoài", new TelegramApiException("x", 403)))).isTrue();
    }

    /** Kênh khác (không phải Telegram) cũng phải được phân loại như nhau để pipeline gửi dùng chung. */
    @Test
    void loiApiCuaKenhBatKy_phanLoaiTheoMaLoi() {
        assertThat(FailureClassifier.isPermanentFailure(new ChannelApiException("x", 403, null))).isTrue();
        assertThat(FailureClassifier.isPermanentFailure(new ChannelApiException("x", 429, 10))).isFalse();
        assertThat(FailureClassifier.isPermanentFailure(new ChannelApiException("mất mạng", new java.io.IOException())))
                .isFalse();
    }

    @Test
    void facebookTokenHoacQuyenKhongHopLe_laLoiVinhVien() {
        for (int code : new int[] {10, 100, 190, 200}) {
            assertThat(FailureClassifier.isPermanentFailure(new FacebookApiException("x", code)))
                    .as("mÃ£ %d", code)
                    .isTrue();
        }
        assertThat(FailureClassifier.isPermanentFailure(new FacebookApiException("x", 613))).isFalse();
    }

    @Test
    void databaseMatKetNoi_laLoiNhatThoi() {
        assertThat(FailureClassifier.isTransientFailure(new DataAccessResourceFailureException("down"))).isTrue();
        assertThat(FailureClassifier.isTransientFailure(new CannotCreateTransactionException("down"))).isTrue();
    }

    @Test
    void loiKhongNhanRa_khongPhaiNhatThoi() {
        assertThat(FailureClassifier.isTransientFailure(new IllegalStateException("khác"))).isFalse();
    }
}
