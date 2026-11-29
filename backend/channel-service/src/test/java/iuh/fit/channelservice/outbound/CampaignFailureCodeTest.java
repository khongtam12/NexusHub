package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.exception.TelegramApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignFailureCodeTest {

    private static TelegramApiException telegram(int code, String description) {
        return new TelegramApiException("Telegram từ chối yêu cầu sendMessage: " + description, code);
    }

    @Test
    void blockedBotIsRecognised() {
        assertThat(CampaignFailureCode.of(telegram(403, "Forbidden: bot was blocked by the user")))
                .isEqualTo(CampaignFailureCode.BOT_BLOCKED);
    }

    @Test
    void unreachableRecipientIsRecognised() {
        assertThat(CampaignFailureCode.of(telegram(403, "Forbidden: user is deactivated")))
                .isEqualTo(CampaignFailureCode.RECIPIENT_UNAVAILABLE);
        assertThat(CampaignFailureCode.of(telegram(400, "Bad Request: chat not found")))
                .isEqualTo(CampaignFailureCode.RECIPIENT_UNAVAILABLE);
        assertThat(CampaignFailureCode.of(telegram(403, "Forbidden: bot can't initiate conversation with a user")))
                .isEqualTo(CampaignFailureCode.RECIPIENT_UNAVAILABLE);
    }

    @Test
    void revokedTokenMeansChannelUnavailable() {
        assertThat(CampaignFailureCode.of(telegram(401, "Unauthorized")))
                .isEqualTo(CampaignFailureCode.CHANNEL_UNAVAILABLE);
    }

    @Test
    void wrappedTelegramErrorIsFoundThroughCauses() {
        RuntimeException wrapped = new RuntimeException("send failed", telegram(403, "Forbidden: bot was blocked by the user"));

        assertThat(CampaignFailureCode.of(wrapped)).isEqualTo(CampaignFailureCode.BOT_BLOCKED);
    }

    @Test
    void anythingElseIsGenericFailure() {
        assertThat(CampaignFailureCode.of(telegram(400, "Bad Request: message is too long")))
                .isEqualTo(CampaignFailureCode.DELIVERY_FAILED);
        assertThat(CampaignFailureCode.of(new TelegramApiException("Không gọi được Telegram API", (Integer) null)))
                .isEqualTo(CampaignFailureCode.DELIVERY_FAILED);
        assertThat(CampaignFailureCode.of(new IllegalStateException("boom")))
                .isEqualTo(CampaignFailureCode.DELIVERY_FAILED);
        assertThat(CampaignFailureCode.of(null)).isEqualTo(CampaignFailureCode.DELIVERY_FAILED);
    }
}
