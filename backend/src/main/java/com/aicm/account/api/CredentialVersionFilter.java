package com.aicm.account.api;

import com.aicm.account.application.AccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class CredentialVersionFilter extends OncePerRequestFilter {
    private final AccountService accountService;

    public CredentialVersionFilter(AccountService accountService) {
        this.accountService = accountService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Object established=request.getSession(false)==null?null:request.getSession(false).getAttribute("AUTH_ESTABLISHED_AT");
        boolean absoluteExpired=established instanceof Long value&&System.currentTimeMillis()-value>=8L*60*60*1000;
        var session = request.getSession(false);
        long now = System.currentTimeMillis();
        Object activity = session == null ? null : session.getAttribute("LAST_USER_REQUEST");
        if (activity == null) activity = established;
        int seconds = session == null ? 0 : session.getMaxInactiveInterval();
        long idleLimit = seconds > 0 ? Math.min(seconds, 1800) * 1000L : 1800000L;
        boolean idle = activity instanceof Long last && now - last >= idleLimit;
        if (session != null && established != null && !idle && !isPolling(request)) {
            session.setAttribute("LAST_USER_REQUEST", now);
        }
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal
                && (idle || absoluteExpired||!accountService.isCredentialVersionCurrent(principal.id(), principal.credentialVersion()))) {
            if (request.getSession(false) != null) {
                request.getSession(false).invalidate();
            }
            SecurityContextHolder.clearContext();
        }
        chain.doFilter(request, response);
    }
    private boolean isPolling(HttpServletRequest request) {
        return "1".equals(request.getHeader("X-AICM-Poll"))
                || request.getRequestURI().endsWith("/notifications/unread-count");
    }
}
