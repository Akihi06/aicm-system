package com.aicm.notification.api;
import com.aicm.account.api.AccountPrincipal;
import com.aicm.notification.DeadlineAlerts;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications/settings")
public class ReminderController {
    public record Options(int hours,boolean email,Boolean details){}
    private final DeadlineAlerts service;
    public ReminderController(DeadlineAlerts service){this.service=service;}
    @GetMapping ApiResponse<?> get(@AuthenticationPrincipal AccountPrincipal user){
        return ApiResponse.success(service.settings(user.id()),TraceContext.current());
    }
    @PutMapping ApiResponse<?> save(@AuthenticationPrincipal AccountPrincipal user,@RequestBody Options options){
        return ApiResponse.success(service.save(user.id(),options.hours(),options.email(),options.details()),TraceContext.current());
    }
}
