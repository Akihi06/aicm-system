package com.aicm.ai;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.task.domain.ExecutionMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/ai")
public class AiController {
    private final AiWorkflowService service;
    private final InferenceJobs jobs;
    public AiController(AiWorkflowService service, InferenceJobs jobs) {
        this.service = service;
        this.jobs = jobs;
    }

    @DeleteMapping("/requests/{id}")
    ApiResponse<?> cancel(@AuthenticationPrincipal AccountPrincipal user, @PathVariable java.util.UUID id) {
        return ok(jobs.cancel(user.id(), id));
    }

    @PostMapping("/extract/text") ApiResponse<?> extractText(@AuthenticationPrincipal AccountPrincipal user,@Valid @RequestBody TextExtractRequest request){return ok(service.extractText(user.id(),request.rawContent(),request.sourceMessageDate()));}
    @PostMapping(value="/extract/image",consumes="multipart/form-data") ApiResponse<?> extractImage(@AuthenticationPrincipal AccountPrincipal user,@RequestParam MultipartFile image,@RequestParam(required=false) LocalDate sourceMessageDate) throws IOException{return ok(service.extractImage(user.id(),image.getBytes(),image.getContentType(),sourceMessageDate));}
    @GetMapping("/drafts") ApiResponse<?> drafts(@AuthenticationPrincipal AccountPrincipal user){return ok(service.listDrafts(user.id()));}
    @PatchMapping("/drafts/{id}") ApiResponse<?> updateDraft(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String id,@RequestHeader("If-Match") long version,@Valid @RequestBody UpdateDraftRequest request){return ok(service.updateDraft(user.id(),id,version,request.title(),request.requirement(),instant(request.dueAt()),request.personHints(),request.uncertainFields()));}
    @DeleteMapping("/drafts/{id}") ApiResponse<?> deleteDraft(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String id){service.deleteDraft(user.id(),id);return ok(java.util.Map.of("deleted",true));}
    @PostMapping("/drafts/confirm") ApiResponse<?> confirm(@AuthenticationPrincipal AccountPrincipal user,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody ConfirmDraftsRequest request){return ok(service.confirm(user.id(),key,request.draftIds(),request.destination(),request.spaceId(),request.executionMode(),request.executorIds(),request.assignments()));}
    @PostMapping("/suggestions") ApiResponse<?> suggest(@AuthenticationPrincipal AccountPrincipal user,@Valid @RequestBody SuggestUpdateRequest request){return ok(service.suggestUpdate(user.id(),request.targetType(),request.targetTaskId(),request.rawContent(),request.sourceMessageDate()));}
    @PostMapping(value="/suggestions/image",consumes="multipart/form-data") ApiResponse<?> suggestImage(@AuthenticationPrincipal AccountPrincipal user,@RequestParam String targetType,@RequestParam String targetTaskId,@RequestParam MultipartFile image,@RequestParam(required=false) LocalDate sourceMessageDate) throws IOException{return ok(service.suggestUpdateImage(user.id(),targetType,targetTaskId,image.getBytes(),image.getContentType(),sourceMessageDate));}
    @GetMapping("/suggestions") ApiResponse<?> suggestions(@AuthenticationPrincipal AccountPrincipal user){return ok(service.listSuggestions(user.id()));}
    @PatchMapping("/suggestions/{id}") ApiResponse<?> updateSuggestion(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String id,@RequestHeader("If-Match") long version,@Valid @RequestBody UpdateSuggestionRequest request){return ok(service.updateSuggestion(user.id(),id,version,request.title(),request.requirement(),instant(request.dueAt()),request.changedFields()));}
    @PostMapping("/suggestions/{id}/apply") ApiResponse<?> apply(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String id,@RequestHeader("If-Match") long version){return ok(service.applySuggestion(user.id(),id,version));}
    @DeleteMapping("/suggestions/{id}") ApiResponse<?> discard(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String id,@RequestHeader("If-Match") long version){service.discardSuggestion(user.id(),id,version);return ok(java.util.Map.of("discarded",true));}

    private static Instant instant(String value){if(value==null||value.isBlank())return null;try{return Instant.parse(value);}catch(DateTimeParseException ignored){try{return OffsetDateTime.parse(value).toInstant();}catch(DateTimeParseException e){throw new com.aicm.task.application.TaskException("AI-DATE-FORMAT",HttpStatus.BAD_REQUEST,"截止时间格式不正确");}}}
    private static <T> ApiResponse<T> ok(T data){return ApiResponse.success(data,TraceContext.current());}
    public record TextExtractRequest(@NotBlank @Size(max=4000) String rawContent,LocalDate sourceMessageDate){}
    public record UpdateDraftRequest(@NotBlank @Size(max=100) String title,@Size(max=2000) String requirement,String dueAt,List<String> personHints,List<String> uncertainFields){}
    public record ConfirmDraftsRequest(@NotEmpty @Size(max=20) List<String> draftIds,String destination,String spaceId,ExecutionMode executionMode,List<String> executorIds,java.util.Map<String,AiWorkflowService.Assignment> assignments){}
    public record SuggestUpdateRequest(@NotBlank String targetType,@NotBlank String targetTaskId,@NotBlank @Size(max=4000) String rawContent,LocalDate sourceMessageDate){}
    public record UpdateSuggestionRequest(@Size(max=100) String title,@Size(max=2000) String requirement,String dueAt,@NotEmpty List<String> changedFields){}
}
