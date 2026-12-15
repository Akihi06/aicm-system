package com.aicm.shared.system;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.governance.GovernanceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemStatusController {

    private final DependencyHealthService dependencyHealthService;

    private final GovernanceService governance;

    public SystemStatusController(DependencyHealthService dependencyHealthService, GovernanceService governance) {
        this.governance = governance;
        this.dependencyHealthService = dependencyHealthService;
    }

    @GetMapping("/status")
    ApiResponse<SystemStatus> status(@AuthenticationPrincipal AccountPrincipal user) {
        governance.requireAdmin(user.id());
        return ApiResponse.success(dependencyHealthService.currentStatus(), TraceContext.current());
    }
}

