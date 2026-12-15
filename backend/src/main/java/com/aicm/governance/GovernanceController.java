package com.aicm.governance;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/governance")
public class GovernanceController {
    private final GovernanceService service; public GovernanceController(GovernanceService service){this.service=service;}
    @GetMapping("/recent-spaces/{spaceId}/targets")
    ApiResponse<?> recentTargets(@AuthenticationPrincipal AccountPrincipal u, @PathVariable String spaceId) {
        return ok(service.recentTargets(u.id(),spaceId));
    }

    @GetMapping("/recent-spaces")
    ApiResponse<?> recent(@AuthenticationPrincipal AccountPrincipal u) {
        return ok(service.recentSpaces(u.id()));
    }

    @GetMapping("/admin/{kind}/{id}/attachment")
    ResponseEntity<byte[]> attachment(@AuthenticationPrincipal AccountPrincipal u,
                                      @PathVariable String kind, @PathVariable String id) {
        var material = service.material(u.id(),kind,id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType("image/png".equals(material.type()) ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .body(material.content());
    }

    @GetMapping("/me") ApiResponse<?> me(@AuthenticationPrincipal AccountPrincipal u){return ok(service.me(u.id()));}
    @PostMapping("/reports") ApiResponse<?> report(@AuthenticationPrincipal AccountPrincipal u,@Valid @RequestBody ReportRequest r){return ok(service.submitReport(u.id(),r.spaceId(),r.targetType(),r.targetId(),r.category(),r.description(),r.expectedAction(),null,null));}
    @PostMapping(value="/reports-with-attachment",consumes="multipart/form-data") ApiResponse<?> reportFile(@AuthenticationPrincipal AccountPrincipal u,@RequestParam String spaceId,@RequestParam String targetType,@RequestParam String targetId,@RequestParam String category,@RequestParam String description,@RequestParam String expectedAction,@RequestParam(required=false) MultipartFile attachment)throws IOException{return ok(service.submitReport(u.id(),spaceId,targetType,targetId,category,description,expectedAction,attachment==null?null:attachment.getBytes(),attachment==null?null:attachment.getContentType()));}
    @GetMapping("/reports/mine") ApiResponse<?> mine(@AuthenticationPrincipal AccountPrincipal u){return ok(service.myReports(u.id()));}
    @GetMapping("/actions/mine") ApiResponse<?> actions(@AuthenticationPrincipal AccountPrincipal u){return ok(service.myActions(u.id()));}
    @GetMapping("/admin/history")
    ApiResponse<?> history(@AuthenticationPrincipal AccountPrincipal u) {
        return ok(service.history(u.id()));
    }
    @GetMapping("/admin/reports") ApiResponse<?> pending(@AuthenticationPrincipal AccountPrincipal u){return ok(service.pendingReports(u.id()));}
    @PatchMapping("/admin/reports/{id}/priority") ApiResponse<?> priority(@AuthenticationPrincipal AccountPrincipal u,@PathVariable String id,@Valid @RequestBody PriorityRequest r){return ok(service.adjustPriority(u.id(),id,r.priority(),r.reason()));}
    @PostMapping("/admin/reports/{id}/review") ApiResponse<?> review(@AuthenticationPrincipal AccountPrincipal u,@PathVariable String id,@Valid @RequestBody ReviewRequest r){return ok(service.review(u.id(),id,r.decision(),r.action(),r.reason(),r.malicious(),r.restrictionDays(),r.maliciousEvidence()));}
    @PostMapping("/appeals") ApiResponse<?> appeal(@AuthenticationPrincipal AccountPrincipal u,@Valid @RequestBody AppealRequest r){return ok(service.appeal(u.id(),r.actionId(),r.reason(),null,null));}
    @PostMapping(value="/appeals-with-attachment",consumes="multipart/form-data") ApiResponse<?> appealFile(@AuthenticationPrincipal AccountPrincipal u,@RequestParam String actionId,@RequestParam String reason,@RequestParam(required=false) MultipartFile attachment)throws IOException{return ok(service.appeal(u.id(),actionId,reason,attachment==null?null:attachment.getBytes(),attachment==null?null:attachment.getContentType()));}
    @GetMapping("/admin/appeals") ApiResponse<?> pendingAppeals(@AuthenticationPrincipal AccountPrincipal u){return ok(service.pendingAppeals(u.id()));}
    @PostMapping("/admin/appeals/{id}/review") ApiResponse<?> reviewAppeal(@AuthenticationPrincipal AccountPrincipal u,@PathVariable String id,@Valid @RequestBody AppealReviewRequest r){return ok(service.reviewAppeal(u.id(),id,r.decision(),r.reason()));}
    private static <T>ApiResponse<T>ok(T d){return ApiResponse.success(d,TraceContext.current());}
    public record ReportRequest(@NotBlank String spaceId,@NotBlank String targetType,@NotBlank String targetId,@NotBlank String category,@NotBlank @Size(min=10,max=1000) String description,@NotBlank String expectedAction){}
    public record PriorityRequest(@NotBlank String priority,@NotBlank @Size(max=1000) String reason){}
    public record ReviewRequest(@NotBlank String decision,String action,@NotBlank @Size(max=1000) String reason,boolean malicious,@Min(1)@Max(7)Integer restrictionDays,String maliciousEvidence){}
    public record AppealRequest(@NotBlank String actionId,@NotBlank @Size(min=10,max=1000) String reason){}
    public record AppealReviewRequest(@NotBlank String decision,@NotBlank @Size(max=1000) String reason){}
}
