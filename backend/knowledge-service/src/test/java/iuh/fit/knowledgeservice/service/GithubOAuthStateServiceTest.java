package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) D7 --
// state chống CSRF cho luồng cài đặt GitHub App. Test thuần, KHÔNG cần
// mạng/GitHub thật.
class GithubOAuthStateServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef"; // 33 byte, đủ 32 byte tối thiểu HS256

    private static GithubOAuthStateService service() {
        GithubOAuthStateService service = new GithubOAuthStateService();
        service.stateSecret = SECRET;
        return service;
    }

    @Test
    void issueThenVerify_roundTripsCorrectClaims() {
        GithubOAuthStateService service = service();

        String state = service.issue("tenant-1", "user-1");
        GithubOAuthStateService.StatePayload payload = service.verify(state);

        assertEquals("tenant-1", payload.tenantId());
        assertEquals("user-1", payload.userId());
    }

    @Test
    void verify_wrongSecret_rejected() {
        GithubOAuthStateService issuer = service();
        String state = issuer.issue("tenant-1", "user-1");

        GithubOAuthStateService verifierWithDifferentSecret = new GithubOAuthStateService();
        verifierWithDifferentSecret.stateSecret = "different-secret-32-bytes-min!!!!";

        assertThrows(ResponseStatusException.class, () -> verifierWithDifferentSecret.verify(state));
    }

    @Test
    void verify_tamperedState_rejected() {
        GithubOAuthStateService service = service();
        String state = service.issue("tenant-1", "user-1");
        // Đổi 1 ký tự trong phần payload (sau dấu chấm đầu) -- chữ ký không còn khớp.
        int dot = state.indexOf('.');
        char[] chars = state.toCharArray();
        chars[dot + 5] = chars[dot + 5] == 'a' ? 'b' : 'a';
        String tampered = new String(chars);

        assertThrows(ResponseStatusException.class, () -> service.verify(tampered));
    }

    @Test
    void verify_blankState_rejected() {
        GithubOAuthStateService service = service();
        assertThrows(ResponseStatusException.class, () -> service.verify(""));
        assertThrows(ResponseStatusException.class, () -> service.verify(null));
    }

    @Test
    void verify_garbageState_rejected() {
        GithubOAuthStateService service = service();
        assertThrows(ResponseStatusException.class, () -> service.verify("khong-phai-jwt"));
    }
}
