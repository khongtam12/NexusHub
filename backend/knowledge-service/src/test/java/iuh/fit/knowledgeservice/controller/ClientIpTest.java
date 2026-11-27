package iuh.fit.knowledgeservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpTest {

    private static MockHttpServletRequest request(String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.9");
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }

    @Test
    void singleTrustedProxyUsesTheLastEntry() {
        assertEquals("203.0.113.7", ClientIp.of(request("198.51.100.1, 203.0.113.7"), 1));
    }

    @Test
    void nginxInFrontOfTheGatewayUsesTheEntryAddedByNginx() {
        assertEquals("203.0.113.7", ClientIp.of(request("203.0.113.7, 127.0.0.1"), 2));
    }

    @Test
    void entriesSpoofedByTheClientAreIgnored() {
        assertEquals("203.0.113.7", ClientIp.of(request("1.1.1.1, 2.2.2.2, 203.0.113.7, 127.0.0.1"), 2));
    }

    @Test
    void headerShorterThanTheHopCountFallsBackToTheFirstEntry() {
        assertEquals("203.0.113.7", ClientIp.of(request("203.0.113.7"), 2));
    }

    @Test
    void blankEntriesAreSkipped() {
        assertEquals("203.0.113.7", ClientIp.of(request("203.0.113.7, , 127.0.0.1 "), 2));
    }

    @Test
    void missingHeaderUsesTheRemoteAddress() {
        assertEquals("10.0.0.9", ClientIp.of(request(null), 1));
        assertEquals("10.0.0.9", ClientIp.of(request("  "), 2));
    }

    @Test
    void nonPositiveHopCountIsTreatedAsOne() {
        assertEquals("127.0.0.1", ClientIp.of(request("203.0.113.7, 127.0.0.1"), 0));
    }
}
