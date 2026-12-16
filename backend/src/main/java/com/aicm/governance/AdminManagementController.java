package com.aicm.governance;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/admin/accounts")
public class AdminManagementController {
    private final AdminManagementService service;

    public AdminManagementController(AdminManagementService service) {
        this.service = service;
    }

    public record StatusRequest(@NotNull Boolean enabled) {}

    @GetMapping
    ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user) {
        return ApiResponse.success(service.list(user.id()), TraceContext.current());
    }

    @PatchMapping("/{id}")
    ApiResponse<?> setEnabled(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                              @Valid @RequestBody StatusRequest request) {
        service.setEnabled(user.id(), id, request.enabled());
        return ApiResponse.success(true, TraceContext.current());
    }

    @DeleteMapping("/{id}")
    ApiResponse<?> delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        service.delete(user.id(), id);
        return ApiResponse.success(true, TraceContext.current());
    }
}
