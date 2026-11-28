package iuh.fit.channelservice.exception;

import iuh.fit.channelservice.util.FailureClassifier;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZaloBotApiExceptionTest {

    @Test
    void customerSideAndQuotaErrorsArePermanent() {
        for (int code : new int[]{401, 410, 422, 423, 424, 429, 431, 432, 433}) {
            ZaloBotApiException ex = ZaloBotApiException.fromResponse("sendMessage", code, "x");
            assertThat(FailureClassifier.isPermanentFailure(ex)).as("code %s", code).isTrue();
            assertThat(ex.getZaloErrorCode()).isEqualTo(code);
        }
    }

    @Test
    void maintenanceAndInternalErrorsAreRetried() {
        for (int code : new int[]{403, 408, 503}) {
            assertThat(FailureClassifier.isPermanentFailure(ZaloBotApiException.fromResponse("sendMessage", code, "x")))
                    .as("code %s", code).isFalse();
        }
        assertThat(FailureClassifier.isPermanentFailure(new ZaloBotApiException("network", (Integer) null))).isFalse();
    }

    @Test
    void knownCodesGetReadableReason() {
        assertThat(ZaloBotApiException.fromResponse("sendMessage", 429, "Quota exceeded").getMessage())
                .startsWith("Bot Zalo đã hết hạn mức tin trong tháng")
                .contains("429");
        assertThat(ZaloBotApiException.fromResponse("sendMessage", 499, "lạ").getMessage())
                .isEqualTo("Zalo Bot từ chối yêu cầu sendMessage: lạ");
    }
}
