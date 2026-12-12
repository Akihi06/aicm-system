package com.aicm.shared.config;

import com.aicm.account.api.CredentialVersionFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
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
                .csrf(csrf -> csrf.ignoringRequestMatchers(
                        "/api/v1/accounts",
                        "/api/v1/sessions",
                        "/api/v1/sessions/current",
                        "/api/v1/accounts/current/password",
                        "/api/v1/accounts/password-resets",
                        "/api/v1/spaces/**",
                        "/api/v1/tasks/**",
                        "/api/v1/private-tasks/**",
                        "/api/v1/my-tasks",
                        "/api/v1/ai/**",
                        "/api/v1/governance/**",
                        "/api/v1/invitations/**",
                        "/api/v1/notifications/**"
                ))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/v1/system/status").denyAll()
                        .requestMatchers(
                                "/api/v1/accounts",
                                "/api/v1/sessions",
                                "/api/v1/accounts/password-resets",
                                "/actuator/health"
                        ).permitAll()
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

