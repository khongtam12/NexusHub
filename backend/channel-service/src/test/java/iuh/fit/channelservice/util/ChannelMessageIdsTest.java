package iuh.fit.channelservice.util;

import iuh.fit.channelservice.model.ChannelType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChannelMessageIdsTest {

    @Test
    void facebook_buildRaDungDinhDangCu() {
        assertThat(ChannelMessageIds.build("facebook", "fb-1", "m_abc"))
                .isEqualTo("facebook:fb-1:m_abc");
    }

    @Test
    void telegram_refCoDauHaiCham_vanTachDung() {
        String id = ChannelMessageIds.build("telegram", "tg-1", "555:42");

        assertThat(id).isEqualTo("telegram:tg-1:555:42");
        assertThat(ChannelMessageIds.parse("telegram", "tg-1", id)).contains("555:42");
    }

    @Test
    void parse_saiKenh_thiRong() {
        assertThat(ChannelMessageIds.parse("facebook", "fb-1", "facebook:fb-2:m_abc")).isEmpty();
    }

    @Test
    void parse_saiNenTang_thiRong() {
        assertThat(ChannelMessageIds.parse("telegram", "fb-1", "facebook:fb-1:m_abc")).isEmpty();
    }

    @Test
    void parse_kenhLaTienToCuaKenhKhac_thiRong() {
        assertThat(ChannelMessageIds.parse("facebook", "fb-1", "facebook:fb-10:m_abc")).isEmpty();
    }

    @Test
    void parse_chiCoTienTo_thiRong() {
        assertThat(ChannelMessageIds.parse("facebook", "fb-1", "facebook:fb-1:")).isEmpty();
    }

    @Test
    void parse_giaTriTrong_thiRong() {
        assertThat(ChannelMessageIds.parse("facebook", "fb-1", null)).isEmpty();
        assertThat(ChannelMessageIds.parse(null, "fb-1", "facebook:fb-1:m_abc")).isEmpty();
        assertThat(ChannelMessageIds.parse("facebook", " ", "facebook:fb-1:m_abc")).isEmpty();
    }

    @Test
    void build_thieuRef_thiNem() {
        assertThatThrownBy(() -> ChannelMessageIds.build("telegram", "tg-1", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void platformKeyTheoLoaiKenh() {
        assertThat(ChannelMessageIds.platformKeyOf(ChannelType.FB_MESSENGER)).isEqualTo("facebook");
        assertThat(ChannelMessageIds.platformKeyOf(ChannelType.TELEGRAM)).isEqualTo("telegram");
        assertThat(ChannelMessageIds.platformKeyOf(ChannelType.WEB_WIDGET)).isNull();
        assertThat(ChannelMessageIds.platformKeyOf(ChannelType.EMAIL)).isNull();
        assertThat(ChannelMessageIds.platformKeyOf(null)).isNull();
    }
}
