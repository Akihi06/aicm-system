package com.aicm.space.api;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.CollaborationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SpaceController {
    private final CollaborationService service;
    public SpaceController(CollaborationService service){this.service=service;}

    @PostMapping("/spaces") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> create(@AuthenticationPrincipal AccountPrincipal user,
                          @RequestHeader("Idempotency-Key") String key,
                          @Valid @RequestBody CreateSpaceRequest request){
        return ok(service.createSpace(user.id(),key,request.name(),request.description()));
    }
    @GetMapping("/spaces") ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user){return ok(service.listSpaces(user.id()));}
    @GetMapping("/spaces/{spaceId}") ApiResponse<?> get(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId){return ok(service.getSpace(user.id(),spaceId));}
    @PatchMapping("/spaces/{spaceId}") ApiResponse<?> update(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
            @RequestHeader("If-Match") long version,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody UpdateSpaceRequest request){
        return ok(service.updateSpace(user.id(),spaceId,version,key,request.name(),request.description(),request.clearDescription()||request.description()!=null));
    }
    public record TransferRequest(@NotBlank String action, String targetId) {}
    public record ArchiveRequest(@NotNull Boolean archived) {}
    @PostMapping("/spaces/{spaceId}/transfer")
    ApiResponse<?> transfer(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
            @RequestHeader("If-Match") long version,@Valid @RequestBody TransferRequest request) {
        return ok(service.transfer(user.id(),spaceId,version,request.action(),request.targetId()));
    }
    @PostMapping("/spaces/{spaceId}/archive")
    ApiResponse<?> archive(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
            @RequestHeader("If-Match") long version,@Valid @RequestBody ArchiveRequest request) {
        return ok(service.archive(user.id(),spaceId,version,request.archived()));
    }
    @GetMapping("/spaces/{spaceId}/impact")
    ApiResponse<?> impact(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId) {
        return ok(service.impact(user.id(),spaceId));
    }
    @DeleteMapping("/spaces/{spaceId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void dissolve(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,@RequestHeader("If-Match") long version,
                  @RequestParam(defaultValue="false") boolean confirmed,
                  @RequestBody(required=false) com.aicm.space.application.CollaborationRepository.Impact impact){
        service.dissolveSpace(user.id(),spaceId,version,confirmed,impact);
    }

    @GetMapping("/spaces/{spaceId}/sync")
    ApiResponse<?> sync(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
                        @RequestParam(required=false) String task){
        return ok(service.sync(user.id(),spaceId,task));
    }
    @GetMapping("/spaces/{spaceId}/members") ApiResponse<?> members(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId){return ok(service.listMembers(user.id(),spaceId));}
    @GetMapping("/spaces/{spaceId}/changes") ApiResponse<?> changes(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId){return ok(service.listSpaceChanges(user.id(),spaceId));}
    public record DeputyRequest(@NotNull Boolean enabled) {}
    @PutMapping("/spaces/{spaceId}/members/{memberId}/deputy")
    ApiResponse<?> deputy(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
                          @PathVariable String memberId,@Valid @RequestBody DeputyRequest body){
        service.deputy(user.id(),spaceId,memberId,body.enabled());
        return ok(true);
    }
    @DeleteMapping("/spaces/{spaceId}/members/{memberId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,@PathVariable String memberId,
                @RequestParam(defaultValue="false") boolean confirmed){service.removeMember(user.id(),spaceId,memberId,confirmed);}

    @PostMapping("/spaces/{spaceId}/leave") @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
               @RequestParam(defaultValue="false") boolean confirmed){service.leaveSpace(user.id(),spaceId,confirmed);}

    @GetMapping("/spaces/{spaceId}/invitations")
    ApiResponse<?> sent(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId){
        return ok(service.sentInvitations(user.id(),spaceId));
    }

    @DeleteMapping("/spaces/{spaceId}/invitations/{invitationId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,@PathVariable String invitationId){
        service.cancelInvitation(user.id(),spaceId,invitationId);
    }

    @PostMapping("/spaces/{spaceId}/invitations") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> invite(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId,
                          @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody InviteMemberRequest request){
        return ok(service.invite(user.id(),spaceId,key,request.inviteeAccount(),request.message()));
    }
    @GetMapping("/invitations") ApiResponse<?> invitations(@AuthenticationPrincipal AccountPrincipal user){return ok(service.listInvitations(user.id()));}
    @PostMapping("/invitations/{invitationId}/responses") ApiResponse<?> respond(@AuthenticationPrincipal AccountPrincipal user,
            @PathVariable String invitationId,@RequestBody InvitationResponseRequest request){return ok(service.respondInvitation(user.id(),invitationId,request.accept()));}

    private static <T> ApiResponse<T> ok(T data){return ApiResponse.success(data,TraceContext.current());}
    public record CreateSpaceRequest(@NotBlank @Size(max=100) String name,@Size(max=1000) String description){}
    public record UpdateSpaceRequest(@Size(max=100) String name,@Size(max=1000) String description,boolean clearDescription){}
    public record InviteMemberRequest(@NotBlank @Size(max=32) String inviteeAccount,@Size(max=200) String message){}
    public record InvitationResponseRequest(boolean accept){}
}
