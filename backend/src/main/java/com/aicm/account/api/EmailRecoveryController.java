package com.aicm.account.api;

import com.aicm.account.application.EmailRecoveryService;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/accounts")
public class EmailRecoveryController {
    private final EmailRecoveryService service;
    public EmailRecoveryController(EmailRecoveryService service) { this.service = service; }

    record Binding(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(max=128) String password) {}
    record Verification(@NotBlank @Email @Size(max=254) String email, @NotBlank @Pattern(regexp="[0-9]{6}") String code) {}
    record Request(@NotBlank @Pattern(regexp="[A-Za-z0-9_]{4,32}") String username) {}
    record Registration(@NotBlank @Pattern(regexp="[A-Za-z0-9_]{4,32}") String username,
                        @NotBlank @Email @Size(max=254) String email) {}
    record Reset(@NotBlank @Pattern(regexp="[A-Za-z0-9_]{4,32}") String username,
                 @NotBlank @Pattern(regexp="[0-9]{6}") String code,
                 @NotBlank @Size(max=128) String newPassword, @NotBlank @Size(max=128) String newPasswordConfirmation) {}

    @GetMapping("/current/email")
    ApiResponse<?> status(@AuthenticationPrincipal AccountPrincipal user) {
        return ApiResponse.success(service.status(user.username()), TraceContext.current());
    }

    @PostMapping("/registration/codes")
    ApiResponse<?> sendRegistration(@Valid @RequestBody Registration input, HttpServletRequest request) {
        service.sendRegistration(input.username(), input.email(), request.getRemoteAddr());
        return ApiResponse.success(Map.of("sent", true), TraceContext.current());
    }

    @PostMapping("/current/email/codes")
    ApiResponse<?> sendBinding(@AuthenticationPrincipal AccountPrincipal user, @Valid @RequestBody Binding input,
                               HttpServletRequest request) {
        service.sendBinding(user.username(), input.password(), input.email(), request.getRemoteAddr());
        return ApiResponse.success(Map.of("sent", true), TraceContext.current());
    }

    @PutMapping("/current/email")
    ApiResponse<?> bind(@AuthenticationPrincipal AccountPrincipal user, @Valid @RequestBody Verification input) {
        return ApiResponse.success(service.bind(user.username(), input.email(), input.code()), TraceContext.current());
    }

    @PostMapping("/email-resets/codes")
    ApiResponse<?> sendReset(@Valid @RequestBody Request input, HttpServletRequest request) {
        service.requestReset(input.username(), request.getRemoteAddr());
        return ApiResponse.success(Map.of("accepted", true), TraceContext.current());
    }

    @PostMapping("/email-resets")
    ApiResponse<?> reset(@Valid @RequestBody Reset input) {
        var result = service.reset(input.username(), input.code(), input.newPassword(), input.newPasswordConfirmation());
        return ApiResponse.success(CredentialChangeResponse.from(result), TraceContext.current());
    }
}
