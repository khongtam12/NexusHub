package iuh.fit.channelservice.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WidgetOriginPolicyTest {

    private static final Map<String, Object> ENFORCED =
            Map.of("enforceDomain", true, "domain", "shop.example.com, Other.Example.org");

    @Test
    void anyOriginPassesWhenEnforcementIsOff() {
        assertThat(WidgetOriginPolicy.isAllowed(Map.of("domain", "shop.example.com"), "https://evil.test")).isTrue();
        assertThat(WidgetOriginPolicy.isAllowed(Map.of("enforceDomain", false), null)).isTrue();
        assertThat(WidgetOriginPolicy.isAllowed(null, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://shop.example.com",
            "http://shop.example.com:8443",
            "https://www.shop.example.com",
            "https://SHOP.example.com",
            "https://other.example.org"
    })
    void listedDomainsPass(String origin) {
        assertThat(WidgetOriginPolicy.isAllowed(ENFORCED, origin)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "null",
            "https://evil.test",
            "https://shop.example.com.evil.test",
            "https://evilshop.example.com",
            "https://sub.shop.example.com"
    })
    void otherOriginsAreRejected(String origin) {
        assertThat(WidgetOriginPolicy.isAllowed(ENFORCED, origin)).isFalse();
    }

    @Test
    void enforcementWithoutDomainsRejectsEverything() {
        assertThat(WidgetOriginPolicy.isAllowed(Map.of("enforceDomain", true), "https://shop.example.com")).isFalse();
    }

    @Test
    void readsEnforcementStoredAsText() {
        assertThat(WidgetOriginPolicy.isEnforced(Map.of("enforceDomain", "true"))).isTrue();
    }

    @Test
    void detectsDeclaredDomains() {
        assertThat(WidgetOriginPolicy.hasDomains(ENFORCED)).isTrue();
        assertThat(WidgetOriginPolicy.hasDomains(Map.of("domain", " , "))).isFalse();
        assertThat(WidgetOriginPolicy.hasDomains(Map.of())).isFalse();
    }
}
