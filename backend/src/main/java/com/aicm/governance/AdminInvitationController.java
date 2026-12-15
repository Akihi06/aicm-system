package com.aicm.governance;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/admin/invitations")
public class AdminInvitationController {
    private final AdminInvitationService invitations;

    public AdminInvitationController(AdminInvitationService invitations) {
        this.invitations = invitations;
    }

    @PostMapping
    ResponseEntity<?> issue(@AuthenticationPrincipal AccountPrincipal user) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(invitations.issue(user.id()), TraceContext.current()));
    }

    @GetMapping
    ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user) {
        return ApiResponse.success(invitations.list(user.id()), TraceContext.current());
    }

    @DeleteMapping("/{id}")
    ApiResponse<?> revoke(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        invitations.revoke(user.id(), id);
        return ApiResponse.success(true, TraceContext.current());
    }
}
