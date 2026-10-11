package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.dto.response.AgentStatusResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AgentStatusServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String USER = "user-1";
    private static final String MEMBER = "member-1";
    private static final String STATUS_KEY = "presence:user:" + MEMBER + ":status";
    private static final String ONLINE_KEY = "presence:user:" + MEMBER + ":online";
    private static final String MANUAL_AWAY_KEY = "presence:user:" + MEMBER + ":manual-away";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private MembershipClient membershipClient;

    @InjectMocks
    private AgentStatusService agentStatusService;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(membershipClient.getMemberDetail(TENANT, USER)).thenReturn(Map.of("id", MEMBER, "role", "AGENT"));
        when(redisTemplate.hasKey(MANUAL_AWAY_KEY)).thenReturn(false);
    }

    @Test
    void manualAwayWinsOverAnyOtherKey() {
        when(redisTemplate.hasKey(MANUAL_AWAY_KEY)).thenReturn(true);
        when(valueOps.get(STATUS_KEY)).thenReturn("ONLINE");

        assertThat(agentStatusService.getOwnStatus(TENANT, USER)).isEqualTo(new AgentStatusResponse("AWAY", true));
    }

    @Test
    void onlineWhileTheInboxKeepsThePresenceKeyAlive() {
        when(valueOps.get(STATUS_KEY)).thenReturn("ONLINE");

        assertThat(agentStatusService.getOwnStatus(TENANT, USER)).isEqualTo(new AgentStatusResponse("ONLINE", false));
    }

    @Test
    void offlineWhenNoPresenceKeyIsLeft() {
        when(valueOps.get(STATUS_KEY)).thenReturn(null);

        assertThat(agentStatusService.getOwnStatus(TENANT, USER)).isEqualTo(new AgentStatusResponse("OFFLINE", false));
    }

    @Test
    void goingAwaySetsTheManualFlagForTheCallersMember() {
        agentStatusService.updateOwnStatus(TENANT, USER, null, "AWAY");

        verify(valueOps).set(MANUAL_AWAY_KEY, "1");
        verify(valueOps).set(STATUS_KEY, "AWAY");
    }

    @Test
    void comingBackOnlineClearsTheManualFlag() {
        agentStatusService.updateOwnStatus(TENANT, USER, MEMBER, "ONLINE");

        verify(redisTemplate).delete(MANUAL_AWAY_KEY);
        verify(valueOps).set(STATUS_KEY, "ONLINE", Duration.ofSeconds(70));
        verify(valueOps).set(ONLINE_KEY, "1", Duration.ofSeconds(70));
    }

    @Test
    void cannotChangeAnotherMembersStatus() {
        assertThatThrownBy(() -> agentStatusService.updateOwnStatus(TENANT, USER, "someone-else", "AWAY"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.AGENT_STATUS_FORBIDDEN);

        verify(valueOps, never()).set(anyString(), anyString());
        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void nonMemberIsRejected() {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenReturn(null);

        assertThatThrownBy(() -> agentStatusService.getOwnStatus(TENANT, USER))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.AGENT_STATUS_FORBIDDEN);
    }

    @Test
    void membershipLookupFailureIsRejectedRatherThanTrusted() {
        when(membershipClient.getMemberDetail(TENANT, USER)).thenThrow(new RuntimeException("down"));

        assertThatThrownBy(() -> agentStatusService.updateOwnStatus(TENANT, USER, null, "AWAY"))
                .isInstanceOf(AppException.class);
        verify(valueOps, never()).set(anyString(), anyString());
    }

    @Test
    void missingHeadersAreRejected() {
        assertThatThrownBy(() -> agentStatusService.getOwnStatus(null, USER)).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> agentStatusService.getOwnStatus(TENANT, " ")).isInstanceOf(AppException.class);
    }

    @Test
    void unknownStatusIsRejected() {
        assertThatThrownBy(() -> agentStatusService.updateOwnStatus(TENANT, USER, null, "BUSY"))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_AGENT_STATUS);
    }
}
