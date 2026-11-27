package iuh.fit.channelservice.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.channelservice.service.WidgetOrderIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class WidgetOrderIdentityTest {
    private static final String KEY = "test-only-signing-key-not-for-production";
    private static final String VISITOR_KEY = "separate-visitor-key";
    private static String assertion(String tenant, String channel, String guest, String ref, long now) throws Exception {
        return assertion(tenant, channel, guest, ref, now, now + 60);
    }
    private static String assertion(String tenant, String channel, String guest, String ref, long now, long exp) throws Exception {
        var enc = Base64.getUrlEncoder().withoutPadding();
        var json = new ObjectMapper();
        String signed = enc.encodeToString(json.writeValueAsBytes(Map.of("alg","HS256","typ","JWT"))) + "." +
                enc.encodeToString(json.writeValueAsBytes(Map.of("tenantId",tenant,"channelId",channel,"guestId",guest,
                        "purpose","widget-order-read","iat",now,"exp",exp,"jti",UUID.randomUUID().toString(),"customerRef",ref)));
        return signed + "." + FinTicketIngressProof.hmacSha256Base64Url(KEY, signed);
    }
    @Test void assertionIsBoundToTenantChannelGuestSignatureAndTime() throws Exception {
        var token = assertion("t","c","g","customer1",1000);
        assertEquals("customer1", WidgetIdentityAssertion.verify(token,KEY,"t","c","g",995).customerRef());
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY,"t","c","g",994));
        for (long exp : new long[]{999,1000,1121}) {
            var invalid = assertion("t","c","g","customer1",1000,exp);
            assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(invalid,KEY,"t","c","g",995));
        }
        assertEquals("customer1", WidgetIdentityAssertion.verify(token,KEY,"t","c","g",1000).customerRef());
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY,"t2","c","g",1000));
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY,"t","c2","g",1000));
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY,"t","c","g2",1000));
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY+"x","t","c","g",1000));
        assertThrows(IllegalArgumentException.class, () -> WidgetIdentityAssertion.verify(token,KEY,"t","c","g",1060));
    }
    @Test @EnabledIfEnvironmentVariable(named="RUN_LOCAL_WIDGET_IDENTITY",matches="1")
    void concurrentExchangeSwitchAndLogoutAgainstLocalRedis() throws Exception {
        var factory = new LettuceConnectionFactory("127.0.0.1",6379);
        factory.afterPropertiesSet();
        var workers = Executors.newFixedThreadPool(2);
        try {
            String channel = UUID.randomUUID().toString(), tenant = UUID.randomUUID().toString();
            var service = new WidgetOrderIdentity(new StringRedisTemplate(factory),
                    new MockEnvironment().withProperty("widget.identity.keys."+tenant+"."+channel,KEY),VISITOR_KEY);
            var v = WidgetVisitorToken.issue(VISITOR_KEY, channel);
            long now = Instant.now().getEpochSecond();
            var token = assertion(tenant,channel,v.guestId(),"customerA",now);
            var gate = new CountDownLatch(1);
            Callable<String> exchange = () -> {
                gate.await();
                try { return service.exchange(tenant,channel,v.guestId(),v.visitorToken(),token); }
                catch (ResponseStatusException denied) { assertEquals(401, denied.getStatusCode().value()); return null; }
            };
            var first = workers.submit(exchange);
            var second = workers.submit(exchange);
            gate.countDown();
            String a = first.get(10, TimeUnit.SECONDS), b = second.get(10, TimeUnit.SECONDS);
            assertTrue((a == null) != (b == null));
            UUID old = UUID.fromString(a == null ? b : a);
            assertEquals("customerA",service.resolve(tenant,channel,v.guestId(),v.visitorToken(),old));
            UUID next = UUID.fromString(service.exchange(tenant,channel,v.guestId(),v.visitorToken(),
                    assertion(tenant,channel,v.guestId(),"customerB",now)));
            assertThrows(ResponseStatusException.class, () -> service.resolve(tenant,channel,v.guestId(),v.visitorToken(),old));
            service.revoke(tenant,channel,v.guestId(),v.visitorToken(),old);
            assertEquals("customerB",service.resolve(tenant,channel,v.guestId(),v.visitorToken(),next));
            service.revoke(tenant,channel,v.guestId(),v.visitorToken(),next);
            assertThrows(ResponseStatusException.class, () -> service.resolve(tenant,channel,v.guestId(),v.visitorToken(),next));
        } finally {
            workers.shutdownNow();
            factory.destroy();
        }
    }
}
