package iuh.fit.identityservice.util;

import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CookieUtilTest {

    private final CookieUtil cookieUtil = new CookieUtil();

    @Test
    void setsHttpOnlyAccessAndSevenDayRefreshCookies() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthenticationResponse auth = AuthenticationResponse.builder()
                .userId("u-1")
                .token("access-tok")
                .refreshToken("refresh-tok")
                .authenticated(true)
                .build();

        cookieUtil.setAuthCookies(response, auth);

        List<String> cookies = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(cookies).hasSize(2);
        assertThat(cookies.get(0)).contains("access_token=access-tok").contains("Max-Age=900").contains("HttpOnly");
        assertThat(cookies.get(1)).contains("refresh_token=refresh-tok").contains("Max-Age=604800").contains("HttpOnly");
    }
}
