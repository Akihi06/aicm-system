package com.aicm.account.api;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aicm.account.application.AccountService;
import com.aicm.account.application.AuthRateLimiter;
import com.aicm.account.application.RegistrationResult;
import com.aicm.account.domain.Account;
import com.aicm.account.domain.AccountStatus;
import com.aicm.shared.config.ApiAuthenticationEntryPoint;
import com.aicm.shared.config.SecurityConfig;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = AccountController.class, excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfig.class, ApiAuthenticationEntryPoint.class, CredentialVersionFilter.class})
class AccountControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean AccountService accountService;
    @MockitoBean AuthRateLimiter authRateLimiter;
    private Account account;

    @BeforeEach
    void setUp() {
        account = new Account("5a7847e6-a0db-44ef-b509-68e9f76ee5b8", "akihi06", "$hash", "$recovery",
                0, AccountStatus.ACTIVE, Instant.parse("2026-11-28T00:00:00Z"));
    }

    @Test
    void registrationReturnsRecoveryCodeWithoutLoggingIn() throws Exception {
        given(accountService.register("Akihi06", "correct horse battery staple", "correct horse battery staple"))
                .willReturn(new RegistrationResult(account, "0123456789abcdef0123456789abcdef"));
        mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"Akihi06","password":"correct horse battery staple",
                 "passwordConfirmation":"correct horse battery staple"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.account.username").value("akihi06"))
                .andExpect(jsonPath("$.data.recoveryCode").value("0123456789abcdef0123456789abcdef"));
    }

    @Test
    void loginPersistsServerSession() throws Exception {
        given(accountService.authenticate("akihi06", "correct horse battery staple")).willReturn(account);
        mockMvc.perform(post("/api/v1/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"akihi06\",\"password\":\"correct horse battery staple\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value("akihi06"));
    }

    @Test
    void anonymousCurrentSessionIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/sessions/current"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH-401"));
    }
}
