package iuh.fit.channelservice.service;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.policy.WebWidgetConfigPolicy;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.util.FinTicketIngressProof;
import iuh.fit.channelservice.util.WidgetIdentityAssertion;
import iuh.fit.channelservice.util.WidgetVisitorToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Service
public class WidgetOrderIdentity {

    public record Access(String chatGuest, String sessionKey, String sessionDigest, long expiresAt) {
    }

    public Access access(String tenant, String channel, String guest, String visitor, UUID handle) {
        String prefix = scope(tenant, channel, guest, visitor);
        long expiresAt = Long.parseLong(visitor.split("\\.")[2]);
        if (handle == null)
            return new Access(guest, "", "", expiresAt);
        String ref = resolve(tenant, channel, guest, visitor, handle);
        String mac = FinTicketIngressProof.hmacSha256Base64Url(visitorKey,
                String.join("\n", "widget-chat-v1", tenant, channel, guest, ref));
        String digest;
        try {
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((handle + ":" + ref).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        return new Access("customer_" + mac, prefix + "visitor:" + guest, digest, expiresAt);
    }

    public String saveGrant(String purpose, Access access, String tenant, String channel, String conversation,
            String contact, String message, long ttl) {
        String id = UUID.randomUUID().toString();

        if (Stream.of(tenant, channel, conversation, contact, message, access.chatGuest())
                .anyMatch(s -> s == null || s.contains("\n")))
            throw new IllegalArgumentException();
        String grant = String.join("\n", tenant, channel, conversation, contact, message, access.chatGuest(),
                access.sessionKey(), access.sessionDigest(), Long.toString(access.expiresAt()));
        redis.opsForValue().set("widget:grant:" + purpose + ":" + id, grant, java.time.Duration.ofSeconds(ttl));
        return id;
    }

    private static final DefaultRedisScript<Long> EXCHANGE = new DefaultRedisScript<>("""
            if tonumber(redis.call('TIME')[1]) >= tonumber(ARGV[1]) then return 0 end
            if not redis.call('SET', KEYS[1], '1', 'NX', 'EXAT', ARGV[1]) then return 0 end
            redis.call('SET', KEYS[2], ARGV[2], 'EX', 900)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> REVOKE = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value and string.sub(value,1,37) == ARGV[1] .. ':' then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    public record IdentityKeyStatus(boolean enabled, String keyHint, String rotatedAt, String signingKey) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private final StringRedisTemplate redis;
    private final Environment env;
    private final String visitorKey;
    private final TenantChannelRepository channelRepository;

    public WidgetOrderIdentity(StringRedisTemplate redis, Environment env, String visitorKey) {
        this(redis, env, visitorKey, null);
    }

    @Autowired
    public WidgetOrderIdentity(StringRedisTemplate redis, Environment env,
            @Value("${widget.visitor.token.secret:${WIDGET_VISITOR_TOKEN_SECRET:${FIN_TICKET_INGRESS_SECRET:}}}") String visitorKey,
            TenantChannelRepository channelRepository) {
        this.redis = redis;
        this.env = env;
        this.visitorKey = visitorKey;
        this.channelRepository = channelRepository;
    }

    private TenantChannel requireOwnedWidgetChannel(String tenant, String channelId) {
        if (channelRepository == null || tenant == null || tenant.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        TenantChannel ch = channelRepository.findById(channelId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (ch.getDeletedAt() != null || ch.getChannelType() != ChannelType.WEB_WIDGET
                || !tenant.equals(ch.getTenantId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return ch;
    }

    public String resolveSigningKey(String tenant, String channel) {
        if (channelRepository != null) {
            var opt = channelRepository.findById(channel);
            if (opt.isPresent()) {
                TenantChannel ch = opt.get();
                if (ch.getDeletedAt() == null && ch.getChannelType() == ChannelType.WEB_WIDGET
                        && tenant.equals(ch.getTenantId()) && ch.getConfig() != null) {
                    Object dbKey = ch.getConfig().get(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY);
                    if (dbKey instanceof String s && s.length() >= 32) {
                        return s;
                    }
                }
            }
        }
        return env.getProperty("widget.identity.keys." + tenant + "." + channel);
    }

    public IdentityKeyStatus getIdentityKeyStatus(String tenant, String channelId) {
        TenantChannel ch = requireOwnedWidgetChannel(tenant, channelId);
        Map<String, Object> cfg = ch.getConfig();
        Object dbKey = cfg == null ? null : cfg.get(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY);
        if (dbKey instanceof String s && s.length() >= 32) {
            String hint = cfg.get(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_HINT) instanceof String h
                    ? h : "••••" + s.substring(s.length() - 4);
            String rotated = cfg.get(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_ROTATED_AT) instanceof String r
                    ? r : null;
            return new IdentityKeyStatus(true, hint, rotated, null);
        }
        String envKey = env.getProperty("widget.identity.keys." + tenant + "." + channelId);
        if (envKey != null && envKey.length() >= 32) {
            return new IdentityKeyStatus(true, "env-configured", null, null);
        }
        return new IdentityKeyStatus(false, null, null, null);
    }

    public IdentityKeyStatus rotateIdentityKey(String tenant, String channelId) {
        TenantChannel ch = requireOwnedWidgetChannel(tenant, channelId);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String signingKey = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hint = "••••" + signingKey.substring(signingKey.length() - 4);
        String rotatedAt = Instant.now().toString();
        Map<String, Object> nextConfig = ch.getConfig() != null ? new HashMap<>(ch.getConfig()) : new HashMap<>();
        nextConfig.put(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY, signingKey);
        nextConfig.put(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_HINT, hint);
        nextConfig.put(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_ROTATED_AT, rotatedAt);
        ch.setConfig(nextConfig);
        channelRepository.save(ch);
        return new IdentityKeyStatus(true, hint, rotatedAt, signingKey);
    }

    public void revokeIdentityKey(String tenant, String channelId) {
        TenantChannel ch = requireOwnedWidgetChannel(tenant, channelId);
        if (ch.getConfig() == null) {
            return;
        }
        Map<String, Object> nextConfig = new HashMap<>(ch.getConfig());
        nextConfig.remove(WebWidgetConfigPolicy.CONFIG_IDENTITY_SIGNING_KEY);
        nextConfig.remove(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_HINT);
        nextConfig.remove(WebWidgetConfigPolicy.CONFIG_IDENTITY_KEY_ROTATED_AT);
        ch.setConfig(nextConfig);
        channelRepository.save(ch);
    }

    private String scope(String tenant, String channel, String guest, String visitor) {
        if (!WidgetVisitorToken.verify(visitorKey, channel, guest, visitor))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return "widget:order:{" + tenant + ":" + channel + "}:";
    }

    public String exchange(String tenant, String channel, String guest, String visitor, String assertion) {
        String prefix = scope(tenant, channel, guest, visitor);
        WidgetIdentityAssertion.Claims claims;
        try {
            claims = WidgetIdentityAssertion.verify(assertion,
                    resolveSigningKey(tenant, channel),
                    tenant, channel, guest, Instant.now().getEpochSecond());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        String handle = UUID.randomUUID().toString();
        Long accepted = redis.execute(EXCHANGE, List.of(prefix + "used:" + claims.jti(), prefix + "visitor:" + guest),
                Long.toString(claims.exp()), handle + ":" + claims.customerRef());
        if (!Long.valueOf(1).equals(accepted))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return handle;
    }

    public void revoke(String tenant, String channel, String guest, String visitor, UUID handle) {
        String prefix = scope(tenant, channel, guest, visitor);
        redis.execute(REVOKE, List.of(prefix + "visitor:" + guest), handle.toString());
    }

    /** Internal use only: never resolve by guestId alone. */
    public String resolve(String tenant, String channel, String guest, String visitor, UUID handle) {
        String prefix = scope(tenant, channel, guest, visitor);
        String value = redis.opsForValue().get(prefix + "visitor:" + guest);
        if (value == null || !value.startsWith(handle + ":"))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return value.substring(37);
    }
}
