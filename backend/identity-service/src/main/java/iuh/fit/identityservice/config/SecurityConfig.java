package iuh.fit.identityservice.config;

import iuh.fit.identityservice.security.AdminAccessFailureHandler;
import iuh.fit.identityservice.security.AdminAuthenticationFilter;
import iuh.fit.identityservice.security.InternalServiceAuthFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/api/v1/auth/login",
            "/api/v1/auth/google",
            "/api/v1/auth/register",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            "/api/v1/identity/ping",
            "/api/v1/auth/announcements/active",
            "/actuator/**"
    };

    public static final String ADMIN_PATTERN = "/api/v1/admin/**";
    public static final String AUDIT_LOGS_ENDPOINT = "/api/v1/admin/audit-logs";
    public static final String AUDIT_LOGS_PATTERN = "/api/v1/admin/audit-logs/**";
    public static final String FORCE_LOGOUT_PATTERN = "/api/v1/admin/users/*/force-logout";
    public static final String SEND_PASSWORD_RESET_PATTERN = "/api/v1/admin/users/*/send-password-reset";
    public static final String SCOPE_SUPER_ADMIN = "SCOPE_SUPER_ADMIN";
    public static final String SCOPE_SUPPORT_ADMIN = "SCOPE_SUPPORT_ADMIN";

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            AdminAuthenticationFilter adminAuthenticationFilter,
            InternalServiceAuthFilter internalServiceAuthFilter,
            AdminAccessFailureHandler adminAccessFailureHandler) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers(AUDIT_LOGS_ENDPOINT, AUDIT_LOGS_PATTERN)
                                .hasAuthority(SCOPE_SUPER_ADMIN)
                        .requestMatchers(HttpMethod.GET, ADMIN_PATTERN)
                                .hasAnyAuthority(SCOPE_SUPER_ADMIN, SCOPE_SUPPORT_ADMIN)
                        .requestMatchers(HttpMethod.POST, FORCE_LOGOUT_PATTERN, SEND_PASSWORD_RESET_PATTERN)
                                .hasAnyAuthority(SCOPE_SUPER_ADMIN, SCOPE_SUPPORT_ADMIN)
                        .requestMatchers(ADMIN_PATTERN).hasAuthority(SCOPE_SUPER_ADMIN)
                        .anyRequest().permitAll()
                )
                .exceptionHandling(handling -> handling
                        .defaultAuthenticationEntryPointFor(adminAccessFailureHandler,
                                new AntPathRequestMatcher(ADMIN_PATTERN))
                        .accessDeniedHandler(adminAccessFailureHandler))
                .addFilterBefore(adminAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(internalServiceAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
