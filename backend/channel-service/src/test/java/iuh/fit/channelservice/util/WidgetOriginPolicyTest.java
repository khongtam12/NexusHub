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
    void configuredDomainIsRequiredRegardlessOfLegacyFlag() {
        var config = Map.<String, Object>of("domain", "shop.example.com", "enforceDomain", false);
        assertThat(WidgetOriginPolicy.isAllowed(config, "https://evil.test")).isFalse();
        assertThat(WidgetOriginPolicy.isAllowed(config, "https://shop.example.com")).isTrue();
        assertThat(WidgetOriginPolicy.isAllowed(Map.of("enforceDomain", false), null)).isFalse();
        assertThat(WidgetOriginPolicy.isAllowed(null, null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://shop.example.com",
            "https://shop.example.com:443",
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
            "https://sub.shop.example.com",
            "https://www.shop.example.com",
            "http://shop.example.com",
            "https://shop.example.com:8443",
            "https://shop.example.com/path"
    })
    void otherOriginsAreRejected(String origin) {
        assertThat(WidgetOriginPolicy.isAllowed(ENFORCED, origin)).isFalse();
    }

    @Test
    void enforcementWithoutDomainsRejectsEverything() {
        assertThat(WidgetOriginPolicy.isAllowed(Map.of("enforceDomain", true), "https://shop.example.com")).isFalse();
    }

    @Test
    void supportsExistingLocalConfigurationAndExplicitPorts() {
        var config = Map.<String, Object>of("domain", "localhost:3001, https://www.shop.example.com:8443");
        assertThat(WidgetOriginPolicy.isAllowed(config, "http://localhost:3001")).isTrue();
        assertThat(WidgetOriginPolicy.isAllowed(config, "https://www.shop.example.com:8443")).isTrue();
        assertThat(WidgetOriginPolicy.isAllowed(config, "http://localhost:3000")).isFalse();
        assertThat(WidgetOriginPolicy.isAllowed(config, "https://localhost:3001")).isFalse();
    }

    @Test
    void detectsDeclaredDomains() {
        assertThat(WidgetOriginPolicy.hasDomains(ENFORCED)).isTrue();
        assertThat(WidgetOriginPolicy.hasDomains(Map.of("domain", " , "))).isFalse();
        assertThat(WidgetOriginPolicy.hasDomains(Map.of())).isFalse();
    }
}
