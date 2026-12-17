package com.aicm.account.api;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aicm.account.application.AccountService;
import com.aicm.account.application.AuthRateLimiter;
import com.aicm.account.application.RegistrationResult;
import com.aicm.account.application.RegistrationService;
import com.aicm.account.application.EmailRecoveryService;
import com.aicm.account.domain.Account;
import com.aicm.account.domain.AccountStatus;
import com.aicm.governance.AdminInvitationService;
import com.aicm.task.application.TaskException;
import com.aicm.shared.config.ApiAuthenticationEntryPoint;
import com.aicm.shared.config.CsrfController;
import com.aicm.shared.config.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = {AccountController.class, EmailRecoveryController.class, CsrfController.class}, excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfig.class, ApiAuthenticationEntryPoint.class, CredentialVersionFilter.class, RegistrationService.class})
class AccountControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean AccountService accountService;
    @MockitoBean EmailRecoveryService mail;
    @MockitoBean com.aicm.audit.AuditLog auditLog;
    @MockitoBean AdminInvitationService invitations;
    @MockitoBean com.aicm.governance.GovernanceService governance;
    @MockitoBean AuthRateLimiter authRateLimiter;
    private Account account;

    @BeforeEach
    void setUp() {
        account = new Account("5a7847e6-a0db-44ef-b509-68e9f76ee5b8", "akihi06", "$hash", "$recovery",
                0, AccountStatus.ACTIVE, Instant.parse("2026-11-28T00:00:00Z"));
    }

    @Test
    void registrationCodeRequiresCsrfAndValidEmailButNoLogin() throws Exception {
        var url = "/api/v1/accounts/registration/codes";
        String body = """
                {"username":"Student","email":"student@aicm.test"}
                """;
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("student@aicm.test", "invalid")))
                .andExpect(status().isBadRequest());
        org.mockito.Mockito.verifyNoInteractions(mail);
        mockMvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.sent").value(true));
        org.mockito.Mockito.verify(mail).sendRegistration("Student", "student@aicm.test", "127.0.0.1");
    }

    @Test
    void registrationCannotSilentlyIgnorePartialEmailOrInvalidCode() throws Exception {
        String body = """
                {"username":"Student","password":"example123","passwordConfirmation":"example123",
                "email":"student@aicm.test","emailCode":"012345"}
                """;
        for (String invalid : List.of(body.replace(",\"emailCode\":\"012345\"", ""),
                body.replace("\"email\":\"student@aicm.test\",", ""), body.replace("012345", "abc"))) {
            mockMvc.perform(post("/api/v1/accounts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content(invalid)).andExpect(status().is4xxClientError());
        }
        org.mockito.Mockito.verifyNoInteractions(accountService, invitations, mail);
    }

    @Test
    void registrationReturnsRecoveryCodeWithoutLoggingIn() throws Exception {
        given(accountService.register("Akihi06", "correct horse battery staple", "correct horse battery staple"))
                .willReturn(new RegistrationResult(account, "0123456789abcdef0123456789abcdef"));
        mockMvc.perform(post("/api/v1/accounts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"Akihi06","password":"correct horse battery staple",
                 "passwordConfirmation":"correct horse battery staple"}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.account.username").value("akihi06"))
                .andExpect(jsonPath("$.data.recoveryCode").value("0123456789abcdef0123456789abcdef"));
    }

    @Test
    void blankInvitationCannotFallBackToOrdinaryRegistration() throws Exception {
        given(invitations.register("newadmin", "example123", "example123", ""))
                .willThrow(new TaskException("ADMIN-INVITE-INVALID", org.springframework.http.HttpStatus.BAD_REQUEST,
                        "管理员邀请码无效"));
        mockMvc.perform(post("/api/v1/accounts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"newadmin","password":"example123","passwordConfirmation":"example123","adminInviteCode":""}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ADMIN-INVITE-INVALID"));
        org.mockito.Mockito.verifyNoInteractions(accountService);
    }

    @Test
    void loginPersistsServerSession() throws Exception {
        given(accountService.authenticate("akihi06", "correct horse battery staple")).willReturn(account);
        mockMvc.perform(post("/api/v1/sessions").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"akihi06\",\"password\":\"correct horse battery staple\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.username").value("akihi06"));
    }

    @Test
    void pollingDoesNotExtendShorterConfiguredSession() throws Exception {
        given(accountService.authenticate("akihi06", "correct horse battery staple")).willReturn(account);
        var session = new org.springframework.mock.web.MockHttpSession();
        session.setMaxInactiveInterval(120);
        mockMvc.perform(post("/api/v1/sessions").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"akihi06\",\"password\":\"correct horse battery staple\"}"))
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(session.getMaxInactiveInterval()).isEqualTo(120);
        given(accountService.isCredentialVersionCurrent(account.id(),account.credentialVersion())).willReturn(true);
        long last = System.currentTimeMillis() - 60000L;
        session.setAttribute("LAST_USER_REQUEST",last);
        mockMvc.perform(get("/api/v1/sessions/current").session(session).header("X-AICM-Poll","1"))
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(session.getAttribute("LAST_USER_REQUEST")).isEqualTo(last);
        session.setAttribute("LAST_USER_REQUEST",System.currentTimeMillis() - 121000L);
        mockMvc.perform(get("/api/v1/sessions/current").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anonymousCurrentSessionIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/sessions/current"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-401"));
    }

    @Test
    void registrationWithoutCsrfTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"username":"Akihi06","password":"correct horse battery staple",
                 "passwordConfirmation":"correct horse battery staple"}
                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfBootstrapReturnsSessionToken() throws Exception {
        mockMvc.perform(get("/api/v1/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty());
    }
}
