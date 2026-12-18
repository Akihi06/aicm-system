package com.aicm.shared.config;

import com.aicm.account.api.CredentialVersionFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ApiAuthenticationEntryPoint authenticationEntryPoint,
            CredentialVersionFilter credentialVersionFilter
    ) throws Exception {
        return http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(org.springframework.http.HttpMethod.GET,
                                WebPages.ROUTES).permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.GET,
                                "/index.html", "/favicon.ico", "/assets/**", "/campus/**").permitAll()
                        .requestMatchers(
                                "/api/v1/accounts",
                                "/api/v1/sessions",
                                "/api/v1/accounts/password-resets",
                                "/api/v1/accounts/registration/codes",
                                "/api/v1/accounts/email-resets/codes",
                                "/api/v1/accounts/email-resets",
                                "/api/v1/csrf",
                                "/actuator/health"
                        ).permitAll()
                        .requestMatchers("/api/v1/governance/me").authenticated()
                        .requestMatchers("/api/v1/governance/admin/**", "/api/v1/system/status").hasRole("ADMIN")
                        .requestMatchers("/api/v1/governance/**", "/api/v1/ai/**", "/api/v1/notifications/**",
                                "/api/v1/private-tasks/**", "/api/v1/my-tasks/**", "/api/v1/tasks/**",
                                "/api/v1/spaces/**", "/api/v1/invitations/**").hasRole("MEMBER")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint))
                .addFilterAfter(credentialVersionFilter, SecurityContextHolderFilter.class)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }
}

