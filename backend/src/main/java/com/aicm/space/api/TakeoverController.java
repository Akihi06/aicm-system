package com.aicm.space.api;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.TakeoverService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

@RestController
@RequestMapping("/api/v1")
public class TakeoverController {
    private final TakeoverService service;
    public TakeoverController(TakeoverService service){this.service=service;}
    public record Action(@NotBlank String action,String requestId,String note){}
    public record Review(@NotNull Boolean approve,@NotBlank String reason){}
    @GetMapping("/spaces/{id}/takeover")
    ApiResponse<?> state(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String id){
        return ApiResponse.success(service.state(actor.id(),id),TraceContext.current());
    }
    @PostMapping("/spaces/{id}/takeover")
    ApiResponse<?> submit(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String id,@Valid @RequestBody Action body){
        service.submit(actor.id(),id,body.action(),body.requestId(),body.note());
        return ApiResponse.success(true,TraceContext.current());
    }
    @GetMapping("/governance/admin/takeovers")
    ApiResponse<?> queue(){return ApiResponse.success(service.queue(),TraceContext.current());}
    @PostMapping("/governance/admin/takeovers/{id}/{requestId}")
    ApiResponse<?> review(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String id,
            @PathVariable String requestId,@Valid @RequestBody Review body){
        service.review(actor.id(),id,requestId,body.approve(),body.reason());
        return ApiResponse.success(true,TraceContext.current());
    }
}
