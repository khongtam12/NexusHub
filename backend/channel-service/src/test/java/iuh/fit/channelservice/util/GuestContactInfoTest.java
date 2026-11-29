package iuh.fit.channelservice.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuestContactInfoTest {

    @Test
    void emailIsNormalised() {
        assertThat(GuestContactInfo.parse("  Lan@Example.COM ")).isEqualTo(new GuestContactInfo("lan@example.com", null));
    }

    @Test
    void phoneKeepsOnlyDigitsAndLeadingPlus() {
        assertThat(GuestContactInfo.parse("+84 901-234-567")).isEqualTo(new GuestContactInfo(null, "+84901234567"));
        assertThat(GuestContactInfo.parse("0901 234 567")).isEqualTo(new GuestContactInfo(null, "0901234567"));
    }

    @Test
    void garbageIsIgnored() {
        assertThat(GuestContactInfo.parse("không có")).isEqualTo(new GuestContactInfo(null, null));
        assertThat(GuestContactInfo.parse("12345")).isEqualTo(new GuestContactInfo(null, null));
        assertThat(GuestContactInfo.parse("a@b")).isEqualTo(new GuestContactInfo(null, null));
        assertThat(GuestContactInfo.parse(null)).isEqualTo(new GuestContactInfo(null, null));
    }
}
