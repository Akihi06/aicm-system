package com.aicm.notification.api;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.CollaborationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final CollaborationService service;
    public NotificationController(CollaborationService service){this.service=service;}
    @GetMapping ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){return ok(service.listNotifications(user.id(),page,size));}
    @PatchMapping("/{notificationId}/read") ApiResponse<?> read(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String notificationId){return ok(service.readNotification(user.id(),notificationId));}
    private static <T> ApiResponse<T> ok(T data){return ApiResponse.success(data,TraceContext.current());}
}
