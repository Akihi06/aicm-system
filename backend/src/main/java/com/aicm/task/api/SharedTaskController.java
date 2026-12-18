package com.aicm.task.api;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.CollaborationService;
import com.aicm.space.application.CollaborationException;
import com.aicm.task.domain.ExecutionMode;
import com.aicm.task.domain.ExecutionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SharedTaskController {
    private final CollaborationService service;
    public SharedTaskController(CollaborationService service){this.service=service;}

    private static java.util.Map<String,Integer> weights(java.util.Map<String,java.math.BigDecimal> values) {
        if (values == null) return null;
        var result = new java.util.HashMap<String,Integer>();
        values.forEach((user,n) -> {
            if (n == null || n.signum() <= 0 || n.compareTo(java.math.BigDecimal.valueOf(100)) > 0
                    || n.stripTrailingZeros().scale() > 0)
                throw new CollaborationException("TASK-WEIGHT",HttpStatus.BAD_REQUEST,"工作量须为 1 至 100 的整数");
            result.put(user,n.intValueExact());
        });
        return result;
    }

    @PostMapping("/tasks") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> create(@AuthenticationPrincipal AccountPrincipal user,@RequestHeader("Idempotency-Key") String key,
                          @Valid @RequestBody CreateSharedTaskRequest request){return ok(service.createSharedTask(user.id(),key,request.spaceId(),request.title(),request.requirement(),parseDueAt(request.dueAt()),request.executionMode(),request.executorIds(),weights(request.workloads())));}
    @GetMapping("/spaces/{spaceId}/tasks") ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String spaceId){return ok(service.listTasks(user.id(),spaceId));}
    @GetMapping("/tasks/{taskId}") ApiResponse<?> get(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId){return ok(service.getTask(user.id(),taskId));}
    @PatchMapping("/tasks/{taskId}") ApiResponse<?> update(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId,
            @RequestHeader("If-Match") long version,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody UpdateSharedTaskRequest request){
        return ok(service.updateTask(user.id(),taskId,version,key,request.title(),request.requirement(),request.clearRequirement()||request.requirement()!=null,parseDueAt(request.dueAt()),request.clearDueAt()||request.dueAt()!=null));
    }
    @DeleteMapping("/tasks/{taskId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId,@RequestHeader("If-Match") long version,@RequestParam(defaultValue="false") boolean confirmed){service.deleteTask(user.id(),taskId,version,confirmed);}
    @PutMapping("/tasks/{taskId}/executors") ApiResponse<?> replaceExecutors(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId,
            @RequestHeader("If-Match") long version,@Valid @RequestBody ReplaceExecutorsRequest request){return ok(service.replaceExecutors(user.id(),taskId,version,request.executorIds(),request.reason(),request.executionMode(),weights(request.workloads())));}
    @PatchMapping("/tasks/{taskId}/execution-status") ApiResponse<?> updateStatus(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId,
            @RequestHeader("If-Match") long version,@RequestBody UpdateExecutionStatusRequest request){return ok(service.updateOwnExecutionStatus(user.id(),taskId,version,request.status(),com.aicm.task.application.ProgressLedger.integer(request.progressPercent()),request.restore(),request.personalVersion(),request.progressMode(),request.confirmIncomplete()));}
    @PostMapping("/tasks/{taskId}/comments") @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> comment(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId,@Valid @RequestBody AddCommentRequest request){return ok(service.addComment(user.id(),taskId,request.content(),request.replyTo()));}
    @GetMapping("/tasks/{taskId}/comments") ApiResponse<?> comments(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId){return ok(service.listComments(user.id(),taskId));}
    @GetMapping("/tasks/{taskId}/changes") ApiResponse<?> changes(@AuthenticationPrincipal AccountPrincipal user,@PathVariable String taskId){return ok(service.listChanges(user.id(),taskId));}

    private static <T> ApiResponse<T> ok(T data){return ApiResponse.success(data,TraceContext.current());}
    static Instant parseDueAt(String value){
        if(value==null||value.isBlank())return null;
        try{
            if(value.matches("\\d{4}-\\d{2}-\\d{2}"))return LocalDate.parse(value).plusDays(1).atStartOfDay(ZoneId.of("Asia/Shanghai")).minusNanos(1).toInstant();
            try{return Instant.parse(value);}catch(DateTimeParseException ignored){return OffsetDateTime.parse(value).toInstant();}
        }catch(DateTimeParseException exception){
            throw new CollaborationException("TASK-DUE-FORMAT",HttpStatus.BAD_REQUEST,"截止时间须为 yyyy-MM-dd 或带时区的 ISO-8601 时间");
        }
    }
    public record CreateSharedTaskRequest(@NotBlank String spaceId,@NotBlank @Size(max=100) String title,@Size(max=2000) String requirement,
            String dueAt,@NotNull ExecutionMode executionMode,@NotEmpty List<String> executorIds,java.util.Map<String,java.math.BigDecimal> workloads){}
    public record UpdateSharedTaskRequest(@Size(max=100) String title,@Size(max=2000) String requirement,boolean clearRequirement,String dueAt,boolean clearDueAt){}
    public record ReplaceExecutorsRequest(ExecutionMode executionMode,@NotEmpty List<String> executorIds,@NotBlank @Size(max=300) String reason,java.util.Map<String,java.math.BigDecimal> workloads){}
    public record UpdateExecutionStatusRequest(ExecutionStatus status,java.math.BigDecimal progressPercent,boolean restore, Long personalVersion,String progressMode,boolean confirmIncomplete){}
    public record AddCommentRequest(@NotBlank @Size(max=2000) String content,String replyTo){}
}
