package iuh.fit.channelservice.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private static final String KEY = Base64.getEncoder()
            .encodeToString("test-only-key-32-bytes-!!-123456".getBytes());
    private static final String TOKEN = "123456789:AAF-fake-bot-token-for-testing";

    private SecretCipher cipher;

    @BeforeEach
    void setUp() {
        cipher = new SecretCipher(KEY);
        cipher.initKey();
    }

    @Test
    void maHoaRoiGiaiMaRaDungBanGoc() {
        String encrypted = cipher.encrypt(TOKEN);

        assertThat(encrypted).isNotEqualTo(TOKEN);
        assertThat(encrypted).doesNotContain(TOKEN);
        assertThat(cipher.decrypt(encrypted)).isEqualTo(TOKEN);
    }

    @Test
    void haiLanMaHoaCungGiaTriChoHaiChuoiKhacNhau() {
        assertThat(cipher.encrypt(TOKEN)).isNotEqualTo(cipher.encrypt(TOKEN));
    }

    @Test
    void giaTriPlaintextCuKhongCoTienToThiTraNguyenVen() {
        assertThat(cipher.decrypt(TOKEN)).isEqualTo(TOKEN);
        assertThat(cipher.isEncrypted(TOKEN)).isFalse();
    }

    @Test
    void khongMaHoaChongLenGiaTriDaMaHoa() {
        String once = cipher.encrypt(TOKEN);

        assertThat(cipher.encrypt(once)).isEqualTo(once);
    }

    @Test
    void duLieuBiSuaThiNemLoiChuKhongTraChuoiRac() {
        String encrypted = cipher.encrypt(TOKEN);
        String tampered = encrypted.substring(0, encrypted.length() - 4)
                + (encrypted.endsWith("AAAA") ? "BBBB" : "AAAA");

        assertThatThrownBy(() -> cipher.decrypt(tampered))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Không giải mã được");
    }

    @Test
    void thieuKhoaThiTuChoiKhoiDong() {
        assertThatThrownBy(() -> new SecretCipher("  ").initKey())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CHANNEL_SECRET_ENCRYPTION_KEY");
    }

    @Test
    void khoaSaiDoDaiThiTuChoiKhoiDong() {
        String khoaNgan = Base64.getEncoder().encodeToString("qua-ngan".getBytes());

        assertThatThrownBy(() -> new SecretCipher(khoaNgan).initKey())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 byte");
    }
}
