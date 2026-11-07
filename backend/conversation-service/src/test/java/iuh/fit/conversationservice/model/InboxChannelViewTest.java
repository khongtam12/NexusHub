package iuh.fit.conversationservice.model;

import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InboxChannelViewTest {

    @Test
    void resolvesSidebarKeys() {
        assertThat(InboxChannelView.fromKey("messenger")).isEqualTo(InboxChannelView.MESSENGER);
        assertThat(InboxChannelView.fromKey("EMAIL")).isEqualTo(InboxChannelView.EMAIL);
        assertThat(InboxChannelView.fromKey("whatsapp")).isEqualTo(InboxChannelView.SOCIAL);
    }

    @Test
    void rejectsUnknownKey() {
        assertThatThrownBy(() -> InboxChannelView.fromKey("phone"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INBOX_VIEW_INVALID);
    }
}
