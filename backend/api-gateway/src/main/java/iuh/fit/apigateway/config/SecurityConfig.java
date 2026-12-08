package iuh.fit.apigateway.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.OrServerWebExchangeMatcher;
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

        @Value("${GATEWAY_WIDGET_CORS_ENABLED:false}")
        private boolean widgetCorsEnabled;

        @Autowired
        private ReactiveStringRedisTemplate redisTemplate;

        @Bean
        @Order(1)
        public SecurityWebFilterChain publicFilterChain(ServerHttpSecurity http) {
                return http.securityMatcher(new OrServerWebExchangeMatcher(
                                pathMatchers(
                                                "/api/v1/auth/login",
                                                "/api/v1/auth/google",
                                                "/api/v1/auth/register",
                                                "/api/v1/auth/verify-otp",
                                                "/api/v1/auth/resend-otp",
                                                "/api/v1/auth/forgot-password",
                                                "/api/v1/auth/reset-password",
                                                "/api/v1/auth/refresh",
                                                "/api/v1/auth/logout",
                                                "/api/v1/auth/announcements/active",
                                                "/actuator/**",
                                                "/widget.js",
                                                "/api/v1/public/widget/**",
                                                "/api/v1/public/channel-media/**",
                                                // Avatars and logos: storage-service redirects to a signed link
                                                // for keys under public/ only.
                                                "/api/v1/public/assets/**",
                                                // Telegram gọi webhook không kèm JWT; request được xác thực bằng
                                                // secret token trong header X-Telegram-Bot-Api-Secret-Token.
                                                "/api/v1/public/telegram/**",
                                                "/api/v1/public/zalo-bot/**",
                                                "/api/v1/public/facebook/**",
                                                "/api/v1/public/instagram/**",
                                                "/api/v1/public/billing/**",
                                                "/api/v1/knowledge/public/**",
                                                "/api/v1/public/outbound/**",
                                                // Mailgun does not send a NexusHub JWT. The notification
                                                // service validates Mailgun's HMAC signature instead.
                                                "/api/v1/email/inbound/mailgun",
                                                "/ws/guest"),
                                pathMatchers(HttpMethod.GET, "/api/v1/subscription/plans")))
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
                                .exceptionHandling(errors -> errors
                                                .authenticationEntryPoint((exchange, ex) -> SecurityErrorResponse.write(exchange, HttpStatus.UNAUTHORIZED))
                                                .accessDeniedHandler((exchange, ex) -> SecurityErrorResponse.write(exchange, HttpStatus.FORBIDDEN)))
                                .authorizeExchange(ex -> ex
                                                .pathMatchers(HttpMethod.POST, "/api/v1/member")
                                                .denyAll()
                                                .pathMatchers(
                                                                "/api/v1/storage/presigned-url",
                                                                "/api/v1/storage/upload",
                                                                "/api/v1/storage/delete",
                                                                "/api/v1/storage/download")
                                                .denyAll()
                                                // Authenticated auth endpoints (me, change-password and
                                                // user lookup) are shared by workspace and system admins.
                                                .pathMatchers("/api/v1/auth/**")
                                                .authenticated()
                                                .pathMatchers("/api/v1/admin/audit-logs", "/api/v1/admin/audit-logs/**")
                                                .hasAuthority("SCOPE_SUPER_ADMIN")
                                                .pathMatchers(HttpMethod.GET, "/api/v1/admin/**")
                                                .hasAnyAuthority("SCOPE_SUPER_ADMIN", "SCOPE_SUPPORT_ADMIN")
                                                .pathMatchers(HttpMethod.POST,
                                                                "/api/v1/admin/users/*/force-logout",
                                                                "/api/v1/admin/users/*/send-password-reset")
                                                .hasAnyAuthority("SCOPE_SUPER_ADMIN", "SCOPE_SUPPORT_ADMIN")
                                                .pathMatchers("/api/v1/admin/**")
                                                .hasAuthority("SCOPE_SUPER_ADMIN")
                                                // Every non-public business endpoint is deny-by-default
                                                // for tokens that are not workspace users. New APIs are
                                                // protected without having to extend a manual allow-list.
                                                .pathMatchers("/api/v1/**")
                                                .hasAuthority("SCOPE_USER")
                                                .pathMatchers("/ws", "/ws/**")
                                                .hasAuthority("SCOPE_USER")
                                                .anyExchange().denyAll())
                                .oauth2ResourceServer(oauth2 -> oauth2
                                                .authenticationEntryPoint((exchange, ex) -> SecurityErrorResponse.write(exchange, HttpStatus.UNAUTHORIZED))
                                                .accessDeniedHandler((exchange, ex) -> SecurityErrorResponse.write(exchange, HttpStatus.FORBIDDEN))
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
                String systemRole = principal instanceof JwtAuthenticationToken jwtAuthentication
                                ? jwtAuthentication.getToken().getClaimAsString("scope")
                                : null;
                ServerHttpRequest request = exchange.getRequest()
                                .mutate()
                                .headers(headers -> {
                                        // Never trust identity or system-role headers supplied by a browser.
                                        headers.remove("X-User-Id");
                                        headers.remove("X-System-Role");
                                        if (principal != null) {
                                                headers.set("X-User-Id", principal.getName());
                                        }
                                        if (systemRole != null && !systemRole.isBlank()) {
                                                headers.set("X-System-Role", systemRole);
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
                config.setExposedHeaders(List.of("Set-Cookie", "Authorization", "Retry-After", "X-RateLimit-Remaining"));
                config.setAllowCredentials(true);
                config.setMaxAge(Duration.ofMinutes(10));

                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                if (widgetCorsEnabled) {
                        String prefix = "/api/v1/public/widget";
                        CorsConfiguration widgetRead = widgetCors("GET");
                        CorsConfiguration widgetWrite = widgetCors("POST");
                        source.registerCorsConfiguration(prefix + "/messages/*/reactions", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/messages/*/attachment-urls", widgetRead);
                        source.registerCorsConfiguration(prefix + "/messages/*/media/*", widgetRead);
                        source.registerCorsConfiguration(prefix + "/messages/*/*", widgetRead);
                        source.registerCorsConfiguration(prefix + "/config/*", widgetRead);
                        source.registerCorsConfiguration(prefix + "/session/*", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/identity/*", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/identity/*/logout", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/socket-ticket/*/*", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/attachments", widgetWrite);
                        source.registerCorsConfiguration(prefix + "/messages", widgetWrite);
                        // WebSocket Origin is enforced by the one-use guest ticket in message-service.
                        source.registerCorsConfiguration("/ws/guest", widgetRead);
                }
                source.registerCorsConfiguration("/**", config);
                return source;
        }

        private static CorsConfiguration widgetCors(String method) {
                CorsConfiguration config = new CorsConfiguration();
                config.setAllowedOrigins(List.of("*"));
                config.setAllowCredentials(false);
                config.setAllowedMethods(List.of(method, "OPTIONS"));
                config.setAllowedHeaders(List.of("Content-Type", "X-Widget-Visitor-Token", "X-Widget-Session"));
                config.setExposedHeaders(List.of("Retry-After"));
                config.setMaxAge(Duration.ofMinutes(10));
                return config;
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
