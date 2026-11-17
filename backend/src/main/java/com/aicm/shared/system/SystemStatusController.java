package com.aicm.shared.system;

import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemStatusController {

    private final DependencyHealthService dependencyHealthService;

    public SystemStatusController(DependencyHealthService dependencyHealthService) {
        this.dependencyHealthService = dependencyHealthService;
    }

    @GetMapping("/status")
    ApiResponse<SystemStatus> status() {
        return ApiResponse.success(dependencyHealthService.currentStatus(), TraceContext.current());
    }
}

