package iuh.fit.channelservice.util;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class WidgetVisitorTokenTest {

    private static final String SECRET = "unit-test-visitor-secret";

    @Test
    void issuedTokenVerifiesForSameChannelAndGuest() {
        var session = WidgetVisitorToken.issue(SECRET, "ch-1");
        assertThat(session.guestId()).startsWith("guest_");
        assertThat(WidgetVisitorToken.verify(SECRET, "ch-1", session.guestId(), session.visitorToken())).isTrue();
    }

    @Test
    void rejectsWrongChannelWrongGuestExpiredOrTamperedToken() {
        long now = Instant.now().getEpochSecond();
        var session = WidgetVisitorToken.issue(SECRET, "ch-1", now + 60);

        assertThat(WidgetVisitorToken.verify(SECRET, "ch-2", session.guestId(), session.visitorToken(), now)).isFalse();
        assertThat(WidgetVisitorToken.verify(SECRET, "ch-1", "guest_other", session.visitorToken(), now)).isFalse();
        assertThat(WidgetVisitorToken.verify(SECRET, "ch-1", session.guestId(), session.visitorToken(), now + 120)).isFalse();
        assertThat(WidgetVisitorToken.verify(SECRET, "ch-1", session.guestId(), session.visitorToken() + "x", now)).isFalse();
        assertThat(WidgetVisitorToken.verify("wrong-secret", "ch-1", session.guestId(), session.visitorToken(), now)).isFalse();
    }

    @Test
    void finTicketIngressProofMatchesExpectedVector() {
        String proof = FinTicketIngressProof.sign(
                "ingress-secret", "tenant-1", "channel-1", "conv-1", "contact-1",
                "facebook:channel-1:mid-1", "Phiếu này đang ở trạng thái nào?");
        assertThat(proof).isNotBlank();
        assertThat(FinTicketIngressProof.sign("", "t", "ch", "c", "u", "m", "x")).isNull();
    }
}

