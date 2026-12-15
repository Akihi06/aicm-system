package com.aicm.shared.config;

import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import java.util.Map;
import com.aicm.account.application.EmailRecoveryService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CsrfController {
    private final ObjectProvider<EmailRecoveryService> mail;
    public CsrfController(ObjectProvider<EmailRecoveryService> mail) { this.mail = mail; }

    @GetMapping("/api/v1/csrf")
    ApiResponse<Map<String, Object>> token(CsrfToken token) {
        var service = mail.getIfAvailable();
        return ApiResponse.success(Map.of("token", token.getToken(),
                "emailEnabled", service != null && service.enabled()), TraceContext.current());
    }
}
