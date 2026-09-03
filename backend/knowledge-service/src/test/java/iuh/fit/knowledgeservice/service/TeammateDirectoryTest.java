package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.MembershipClient;
import iuh.fit.knowledgeservice.dto.response.TeammateClientResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P9, D28.
@ExtendWith(MockitoExtension.class)
class TeammateDirectoryTest {

    @Mock
    private MembershipClient membershipClient;

    private TeammateDirectory directory() {
        return new TeammateDirectory(membershipClient);
    }

    private TeammateClientResponse teammate(String userId, String name, String avatarUrl) {
        return TeammateClientResponse.builder().userId(userId).name(name).avatarUrl(avatarUrl).build();
    }

    @Test
    void forTenant_indexesByUserId() {
        when(membershipClient.getTeammatesByTenant(eq("t1"), anyInt()))
                .thenReturn(List.of(teammate("u1", "Truong Truong", "https://cdn/u1.png")));

        Map<String, TeammateDirectory.Teammate> result = directory().forTenant("t1");

        assertEquals("Truong Truong", result.get("u1").name());
        assertEquals("https://cdn/u1.png", result.get("u1").avatarUrl());
    }

    // Bay da ghi trong MembershipClient: MemberController mac dinh limit=10.
    @Test
    void forTenant_passesExplicitLimitAboveMembershipDefault() {
        when(membershipClient.getTeammatesByTenant(anyString(), anyInt())).thenReturn(List.of());

        directory().forTenant("t1");

        verify(membershipClient).getTeammatesByTenant(eq("t1"), intThat(limit -> limit > 10));
    }

    // Fail-soft (D28): membership-service chet thi trang Help Center chi mat
    // dong byline, KHONG duoc nem loi ra ngoai.
    @Test
    void forTenant_whenMembershipFails_returnsEmptyMapInsteadOfThrowing() {
        when(membershipClient.getTeammatesByTenant(anyString(), anyInt()))
                .thenThrow(new RuntimeException("connection refused"));

        Map<String, TeammateDirectory.Teammate> result = assertDoesNotThrow(() -> directory().forTenant("t1"));

        assertTrue(result.isEmpty());
    }

    @Test
    void forTenant_cachesSecondCallWithinTtl() {
        when(membershipClient.getTeammatesByTenant(anyString(), anyInt()))
                .thenReturn(List.of(teammate("u1", "Truong Truong", null)));

        TeammateDirectory directory = directory();
        directory.forTenant("t1");
        directory.forTenant("t1");

        verify(membershipClient, times(1)).getTeammatesByTenant(anyString(), anyInt());
    }

    // Cache am: dich vu kia dang chet thi khong goi lai moi request.
    @Test
    void forTenant_cachesFailureToo() {
        when(membershipClient.getTeammatesByTenant(anyString(), anyInt()))
                .thenThrow(new RuntimeException("down"));

        TeammateDirectory directory = directory();
        directory.forTenant("t1");
        directory.forTenant("t1");

        verify(membershipClient, times(1)).getTeammatesByTenant(anyString(), anyInt());
    }

    // Khong co ten thi bo han -- KHONG rot ve email/id rut gon nhu phia
    // dashboard, vi day la nguon cho route public (D28).
    @Test
    void forTenant_skipsTeammatesWithoutName() {
        when(membershipClient.getTeammatesByTenant(anyString(), anyInt()))
                .thenReturn(List.of(teammate("u1", "  ", null), teammate("u2", null, null)));

        Map<String, TeammateDirectory.Teammate> result = directory().forTenant("t1");

        assertTrue(result.isEmpty());
    }
}
