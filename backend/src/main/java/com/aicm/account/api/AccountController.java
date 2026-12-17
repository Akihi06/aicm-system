package com.aicm.account.api;

import com.aicm.audit.AuditLog;

import com.aicm.account.application.AccountService;
import com.aicm.account.application.AuthRateLimiter;
import com.aicm.account.application.AuthenticationFailedException;
import com.aicm.account.application.RecoveryFailedException;
import com.aicm.account.application.RegistrationResult;
import com.aicm.account.domain.Account;
import com.aicm.account.application.RegistrationService;
import com.aicm.governance.GovernanceService;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    private final AuditLog auditLog;
    private final GovernanceService governance;

    private final AccountService accountService;
    private final RegistrationService registrations;
    private final AuthRateLimiter rateLimiter;
    private final HttpSessionSecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    public AccountController(AccountService accountService, AuthRateLimiter rateLimiter,
                             RegistrationService registrations, AuditLog auditLog, GovernanceService governance) {
        this.governance = governance;
        this.auditLog = auditLog;
        this.registrations = registrations;
        this.accountService = accountService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<RegisterAccountResponse> register(@Valid @RequestBody RegisterAccountRequest request) {
        RegistrationResult result = registrations.register(request.username(), request.password(),
                request.passwordConfirmation(), request.adminInviteCode(), request.email(), request.emailCode());
        return ApiResponse.success(RegisterAccountResponse.from(result), TraceContext.current());
    }

    @PostMapping("/sessions")
    ApiResponse<AccountView> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        String address=httpRequest.getRemoteAddr();
        rateLimiter.check("LOGIN",request.username(),address);
        Account account;
        try { account=accountService.authenticate(request.username(), request.password()); }
        catch (AuthenticationFailedException exception) { auditLog.loginFailed(); rateLimiter.failure("LOGIN",request.username(),address); throw exception; }
        rateLimiter.success("LOGIN",request.username(),address);
        auditLog.record(account.id(), "LOGIN", "ACCOUNT", account.id());
        AccountPrincipal principal = new AccountPrincipal(account.id(), account.username(), account.credentialVersion());
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority(
                        governance.isAdmin(account.id()) ? "ROLE_ADMIN" : "ROLE_MEMBER"))
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);
        // Respect a stricter container timeout, while retaining the 30-minute ceiling.
        int timeout = httpRequest.getSession().getMaxInactiveInterval();
        if (timeout <= 0 || timeout > 1800) httpRequest.getSession().setMaxInactiveInterval(1800);
        httpRequest.getSession().setAttribute("AUTH_ESTABLISHED_AT",System.currentTimeMillis());
        httpRequest.getSession().removeAttribute("LAST_USER_REQUEST");
        return ApiResponse.success(AccountView.from(account), TraceContext.current());
    }

    @GetMapping("/sessions/current")
    ApiResponse<AccountPrincipal> current(Authentication authentication) {
        return ApiResponse.success((AccountPrincipal) authentication.getPrincipal(), TraceContext.current());
    }

    @DeleteMapping("/sessions/current")
    ApiResponse<Map<String, Boolean>> logout(HttpServletRequest request, Authentication authentication) {
        String actor = ((AccountPrincipal) authentication.getPrincipal()).id();
        if (request.getSession(false) != null) {
            request.getSession(false).invalidate();
        }
        SecurityContextHolder.clearContext();
        auditLog.record(actor, "LOGOUT", "ACCOUNT", actor);
        return ApiResponse.success(Map.of("loggedOut", true), TraceContext.current());
    }

    @PutMapping("/accounts/current/password")
    ApiResponse<CredentialChangeResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AccountPrincipal principal = (AccountPrincipal) authentication.getPrincipal();
        var result = accountService.changePassword(principal.id(), request.oldPassword(),
                request.newPassword(), request.newPasswordConfirmation());
        auditLog.record(principal.id(), "PASSWORD_CHANGED", "ACCOUNT", principal.id());
        if (httpRequest.getSession(false) != null) {
            httpRequest.getSession(false).invalidate();
        }
        SecurityContextHolder.clearContext();
        return ApiResponse.success(CredentialChangeResponse.from(result), TraceContext.current());
    }

    @PostMapping("/accounts/password-resets")
    ApiResponse<CredentialChangeResponse> resetPassword(@Valid @RequestBody ResetPasswordRequest request,HttpServletRequest httpRequest) {
        String address=httpRequest.getRemoteAddr();rateLimiter.check("RECOVERY",request.username(),address);
        com.aicm.account.application.CredentialChangeResult result;
        try { result=accountService.resetPassword(request.username(), request.recoveryCode(),request.newPassword(), request.newPasswordConfirmation()); }
        catch (RecoveryFailedException exception) { rateLimiter.failure("RECOVERY",request.username(),address);throw exception; }
        rateLimiter.success("RECOVERY",request.username(),address);
        return ApiResponse.success(CredentialChangeResponse.from(result), TraceContext.current());
    }
}
