package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.response.AgentStatusResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentStatusService {

    public static final String ONLINE = "ONLINE";
    public static final String AWAY = "AWAY";
    public static final String OFFLINE = "OFFLINE";

    private static final Duration ONLINE_TTL = Duration.ofSeconds(70);

    private final StringRedisTemplate redisTemplate;
    private final MembershipClient membershipClient;

    public AgentStatusResponse getOwnStatus(String tenantId, String userId) {
        String memberId = resolveMemberId(tenantId, userId);
        boolean manualAway = Boolean.TRUE.equals(redisTemplate.hasKey(manualAwayKey(memberId)));
        if (manualAway) {
            return new AgentStatusResponse(AWAY, true);
        }
        String status = redisTemplate.opsForValue().get(statusKey(memberId));
        return new AgentStatusResponse(ONLINE.equalsIgnoreCase(status) ? ONLINE : OFFLINE, false);
    }

    public AgentStatusResponse updateOwnStatus(String tenantId, String userId, String requestedAgentId, String status) {
        String memberId = resolveMemberId(tenantId, userId);
        if (requestedAgentId != null && !requestedAgentId.isBlank() && !requestedAgentId.equals(memberId)) {
            log.warn("Rejecting agent status change for another member: userId={}, memberId={}, requested={}",
                    userId, memberId, requestedAgentId);
            throw new AppException(ErrorCode.AGENT_STATUS_FORBIDDEN);
        }

        if (AWAY.equalsIgnoreCase(status)) {
            redisTemplate.opsForValue().set(manualAwayKey(memberId), "1");
            redisTemplate.opsForValue().set(statusKey(memberId), AWAY);
        } else if (ONLINE.equalsIgnoreCase(status)) {
            redisTemplate.delete(manualAwayKey(memberId));
            redisTemplate.opsForValue().set(statusKey(memberId), ONLINE, ONLINE_TTL);
            redisTemplate.opsForValue().set(onlineKey(memberId), "1", ONLINE_TTL);
        } else {
            throw new AppException(ErrorCode.INVALID_AGENT_STATUS);
        }
        return getOwnStatus(tenantId, userId);
    }

    private String resolveMemberId(String tenantId, String userId) {
        if (tenantId == null || tenantId.isBlank() || userId == null || userId.isBlank()) {
            throw new AppException(ErrorCode.AGENT_STATUS_FORBIDDEN);
        }
        Map<String, Object> member;
        try {
            member = membershipClient.getMemberDetail(tenantId, userId);
        } catch (Exception e) {
            log.warn("Could not resolve member for tenantId={}, userId={}: {}", tenantId, userId, e.getMessage());
            throw new AppException(ErrorCode.AGENT_STATUS_FORBIDDEN);
        }
        Object memberId = member != null ? member.get("id") : null;
        if (!(memberId instanceof String id) || id.isBlank()) {
            throw new AppException(ErrorCode.AGENT_STATUS_FORBIDDEN);
        }
        return id;
    }

    private static String statusKey(String memberId) {
        return "presence:user:" + memberId + ":status";
    }

    private static String onlineKey(String memberId) {
        return "presence:user:" + memberId + ":online";
    }

    private static String manualAwayKey(String memberId) {
        return "presence:user:" + memberId + ":manual-away";
    }
}
