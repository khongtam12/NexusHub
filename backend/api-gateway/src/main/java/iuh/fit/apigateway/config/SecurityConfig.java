package iuh.fit.apigateway.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import static org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers.pathMatchers;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;

import javax.crypto.spec.SecretKeySpec;
import java.security.Principal;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

@Configuration
public class SecurityConfig {
        @Value("${jwt.signer-key}")
        private String SECRET;

        @Value("${app.cors.allowed-origins}")
        private String allowedOrigins;

        @Autowired
        private ReactiveStringRedisTemplate redisTemplate;

        @Bean
        @Order(1)
        public SecurityWebFilterChain publicFilterChain(ServerHttpSecurity http) {
                return http.securityMatcher(pathMatchers(
                                "/api/v1/auth/login",
                                "/api/v1/auth/google",
                                "/api/v1/auth/register",
                                "/api/v1/auth/verify-otp",
                                "/api/v1/auth/resend-otp",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/logout",
                                "/widget.js",
                                "/api/v1/public/widget/**",
                                // Telegram gọi webhook không kèm JWT; request được xác thực bằng
                                // secret token trong header X-Telegram-Bot-Api-Secret-Token.
                                "/api/v1/public/telegram/**",
                                "/api/v1/public/facebook/**",
                                "/api/v1/knowledge/public/**",
                                "api/v1/mailboxes/send-test",
                                "/api/v1/conversations/{conversationId}/email/reply",
                                "/ws/guest"))
                                .csrf(csrfSpec -> csrfSpec.disable())
                                .cors(corsSpec -> corsSpec.configurationSource(corsConfigurationSource()))
                                .authorizeExchange(ex -> ex.anyExchange().permitAll())
                                .build();
        }

        @Bean
        @Order(2)
        public SecurityWebFilterChain protectedFilterChain(ServerHttpSecurity http,
                        AuthorizationFilter authorizationFilter) {
                return http
                                .csrf(csrf -> csrf.disable())
                                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                                .authorizeExchange(ex -> ex
                                                .pathMatchers(HttpMethod.POST, "/api/v1/member")
                                                .denyAll()
                                                .pathMatchers(
                                                                "/api/v1/storage/presigned-url",
                                                                "/api/v1/storage/upload",
                                                                "/api/v1/storage/delete",
                                                                "/api/v1/storage/download")
                                                .denyAll()
                                                .pathMatchers(
                                                                "/api/v1/tenant",
                                                                "/api/v1/member",
                                                                "/api/v1/permissions/**",
                                                                "/api/v1/tenant/user/{userId}",
                                                                "/api/v1/member/invitation/send",
                                                                "/api/v1/member/invitation/accept",
                                                                "/api/v1/conversations",
                                                                "/api/v1/notifications/**",
                                                                "/api/v1/messages",
                                                                "/api/v1/storage/**",
                                                                "/api/v1/team-inboxes/tenant/{tenantId}",
                                                                "/api/v1/member/invitation/tenant/{tenantId}/pending",
                                                                "/api/v1/member/invitation/{invitationId}/resend",
                                                                "/api/v1/member/invitation/{invitationId}",
                                                                "/api/v1/tenant/{tenantId}/settings",
                                                                "/api/v1/tenant/{tenantId}",
                                                                "/api/v1/team-inboxes/members/{memberId}",
                                                                "/api/v1/conversations/inbox/{inboxId}",
                                                                "/api/v1/team-inboxes/**",
                                                        "/api/v1/email/templates",
                                                        "/api/v1/email/templates/{id}",
                                                        "/api/v1/email/templates/{id}/toggle",
                                                        "/api/v1/email/templates/preview",
                                                        "/api/v1/email/templates/stats",
                                                        "/api/v1/email/auto-reply-rules",
                                                        "/api/v1/email/auto-reply-rules/{id}",
                                                        "/api/v1/email/auto-reply-rules/{id}/toggle",
                                                        "/api/v1/channels/tenant/email/{tenantId}/active",
                                                        "/api/v1/channel-settings/{tenantId}/{channelType}",
                                                        "/api/v1/channel-settings/{tenantId}/{channelType}/auto-reply",
                                                        "/api/v1/channel-settings/{tenantId}/{channelType}/auto-reply/enabled"

                                                )
                                                .hasAuthority("SCOPE_USER")
                                                .pathMatchers(HttpMethod.GET, "/api/v1/admin/**")
                                                .hasAnyAuthority("SCOPE_SUPER_ADMIN", "SCOPE_SUPPORT_ADMIN")
                                                .pathMatchers(HttpMethod.POST,
                                                                "/api/v1/admin/users/*/force-logout",
                                                                "/api/v1/admin/users/*/send-password-reset")
                                                .hasAnyAuthority("SCOPE_SUPER_ADMIN", "SCOPE_SUPPORT_ADMIN")
                                                .pathMatchers("/api/v1/admin/**")
                                                .hasAuthority("SCOPE_SUPER_ADMIN")
                                                .anyExchange().authenticated())
                                .oauth2ResourceServer(oauth2 -> oauth2
                                                .jwt(jwt -> jwt.jwtDecoder(jwtDecoder())))
                                .addFilterBefore(cookieToAuthFilter(), SecurityWebFiltersOrder.AUTHENTICATION)
                                .addFilterBefore(userHeaderFilter(), SecurityWebFiltersOrder.AUTHENTICATION)
                                .addFilterAfter(authorizationFilter, SecurityWebFiltersOrder.AUTHENTICATION)
                                .build();
        }

        @Bean
        public WebFilter cookieToAuthFilter() {
                return (exchange, chain) -> {
                        HttpCookie cookie = exchange.getRequest().getCookies().getFirst("access_token");

                        if (cookie != null && !cookie.getValue().isBlank()) {
                                String token = cookie.getValue();
                                ServerHttpRequest mutatedRequest = exchange.getRequest()
                                                .mutate()
                                                .header("Authorization", "Bearer " + token)
                                                .build();

                                return chain.filter(exchange.mutate().request(mutatedRequest).build());
                        }

                        return chain.filter(exchange);
                };
        }

        @Bean
        public WebFilter userHeaderFilter() {
                return (exchange, chain) -> exchange.getPrincipal()
                                .map(principal -> withIdentityHeaders(exchange, principal))
                                .defaultIfEmpty(withIdentityHeaders(exchange, null))
                                .flatMap(chain::filter);
        }

        private static ServerWebExchange withIdentityHeaders(ServerWebExchange exchange, Principal principal) {
                String sessionId = principal instanceof JwtAuthenticationToken jwtAuthentication
                                ? jwtAuthentication.getToken().getClaimAsString("sid")
                                : null;
                ServerHttpRequest request = exchange.getRequest()
                                .mutate()
                                .headers(headers -> {
                                        if (principal != null) {
                                                headers.set("X-User-Id", principal.getName());
                                        }
                                        headers.remove("X-Session-Id");
                                        if (sessionId != null && !sessionId.isBlank()) {
                                                headers.set("X-Session-Id", sessionId);
                                        }
                                })
                                .build();
                return exchange.mutate().request(request).build();
        }

        @Bean
        public CorsConfigurationSource corsConfigurationSource() {
                CorsConfiguration config = new CorsConfiguration();

                config.setAllowedOriginPatterns(Arrays.stream(allowedOrigins.split(","))
                                .map(String::trim)
                                .filter(origin -> !origin.isBlank())
                                .toList());
                config.setAllowedMethods(List.of("*"));
                config.setAllowedHeaders(List.of("*"));
                config.setExposedHeaders(List.of("Set-Cookie", "Authorization"));
                config.setAllowCredentials(true);
                config.setMaxAge(Duration.ofMinutes(10));

                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                source.registerCorsConfiguration("/**", config);
                return source;
        }

        @Bean
        public ReactiveJwtDecoder jwtDecoder() {
                SecretKeySpec key = new SecretKeySpec(SECRET.getBytes(), "HmacSHA512");
                ReactiveJwtDecoder signatureDecoder = NimbusReactiveJwtDecoder.withSecretKey(key)
                                .macAlgorithm(MacAlgorithm.HS512)
                                .build();
                return new RevocationAwareJwtDecoder(signatureDecoder, redisTemplate);
        }
}
