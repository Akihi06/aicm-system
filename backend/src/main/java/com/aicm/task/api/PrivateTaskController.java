package com.aicm.task.api;

import java.util.UUID;
import com.aicm.account.api.AccountPrincipal;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.task.application.PrivateTaskService;
import com.aicm.task.application.ProgressLedger;
import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.TaskSource;
import com.aicm.task.infrastructure.TaskPageQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PrivateTaskController {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private final PrivateTaskService service;

    private final TaskPageQuery pages;

    public PrivateTaskController(PrivateTaskService service, TaskPageQuery pages) {
        this.pages = pages;
        this.service = service;
    }

    @PostMapping("/private-tasks")
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<?> create(@AuthenticationPrincipal AccountPrincipal user,
                          @RequestHeader("Idempotency-Key") String key,
                          @Valid @RequestBody CreatePrivateTaskRequest request) {
        return ok(service.create(user.id(), key, request.title(), request.requirement(),
                SharedTaskController.parseDueAt(request.dueAt()), TaskSource.MANUAL,request.progressMode(),ProgressLedger.integer(request.progressPercent())));
    }

    @GetMapping("/private-tasks")
    ApiResponse<?> list(@AuthenticationPrincipal AccountPrincipal user,
                        @RequestParam(required = false) String keyword,
                        @RequestParam(required = false) ExecutionStatus status,
                        @RequestParam(required = false) String dueFrom,
                        @RequestParam(required = false) String dueTo) {
        return ok(service.list(user.id(), keyword, status, startOfDay(dueFrom), exclusiveEnd(dueTo)));
    }

    @GetMapping("/private-tasks/{taskId}")
    ApiResponse<?> get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable String taskId) {
        return ok(service.get(user.id(), taskId));
    }

    @org.springframework.transaction.annotation.Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    @PatchMapping("/private-tasks/{taskId}")
    ApiResponse<?> update(@AuthenticationPrincipal AccountPrincipal user, @PathVariable String taskId,
                          @RequestHeader("If-Match") long version,
                          @Valid @RequestBody UpdatePrivateTaskRequest request) {
        var saved=service.update(user.id(), taskId, version, request.title(), request.requirement(),
                request.clearRequirement() || request.requirement() != null,
                SharedTaskController.parseDueAt(request.dueAt()), request.clearDueAt() || request.dueAt() != null);
        if(request.progressPercent()==null && request.progressMode()==null) return ok(saved);
        return ok(service.progress(user.id(),taskId,saved.version(),request.progressMode(),ProgressLedger.integer(request.progressPercent()),false,request.confirmIncomplete()));
    }

    @PatchMapping("/private-tasks/{taskId}/progress")
    ApiResponse<?> progress(@AuthenticationPrincipal AccountPrincipal user, @PathVariable String taskId,
                            @RequestHeader("If-Match") long version,
                            @Valid @RequestBody UpdateProgressRequest request) {
        return ok(service.progress(user.id(),taskId,version,request.progressMode(),ProgressLedger.integer(request.progressPercent()),request.restore(),request.confirmIncomplete()));
    }

    @DeleteMapping("/private-tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable String taskId,
                @RequestHeader("If-Match") long version,
                @RequestParam(defaultValue = "false") boolean confirmed) {
        service.delete(user.id(), taskId, version, confirmed);
    }

    public record Star(@jakarta.validation.constraints.NotNull Boolean enabled) {}
    public record LegacyStars(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(max=500)
                              java.util.List<@jakarta.validation.constraints.NotNull UUID> ids) {}
    @org.springframework.web.bind.annotation.PutMapping("/my-tasks/{taskId}/star")
    ApiResponse<?> star(@AuthenticationPrincipal AccountPrincipal user,@PathVariable java.util.UUID taskId,
                        @Valid @RequestBody Star body) {
        pages.star(user.id(),taskId,body.enabled());
        return ok(body.enabled());
    }
    @PostMapping("/my-tasks/stars/import")
    ApiResponse<?> importStars(@AuthenticationPrincipal AccountPrincipal user,@Valid @RequestBody LegacyStars body) {
        pages.importStars(user.id(),body.ids());
        return ok(true);
    }

    @PostMapping("/my-tasks/page")
    ApiResponse<?> page(@AuthenticationPrincipal AccountPrincipal user, @Valid @RequestBody TaskPageQuery.Filter filter) {
        return ok(pages.fetch(user.id(), filter));
    }

    @GetMapping("/my-tasks")
    ApiResponse<?> myTasks(@AuthenticationPrincipal AccountPrincipal user,
                           @RequestParam(required = false) String keyword,
                           @RequestParam(required = false) ExecutionStatus status,
                           @RequestParam(required = false) String dueFrom,
                           @RequestParam(required = false) String dueTo) {
        return ok(service.listMyTasks(user.id(), keyword, status, startOfDay(dueFrom), exclusiveEnd(dueTo)));
    }

    private static Instant startOfDay(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value).atStartOfDay(SHANGHAI).toInstant();
        } catch (DateTimeParseException exception) {
            throw new com.aicm.task.application.TaskException("TASK-DATE-FORMAT", HttpStatus.BAD_REQUEST,
                    "日期筛选须为 yyyy-MM-dd");
        }
    }

    private static Instant exclusiveEnd(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return LocalDate.parse(value).plusDays(1).atStartOfDay(SHANGHAI).toInstant();
        } catch (DateTimeParseException exception) {
            throw new com.aicm.task.application.TaskException("TASK-DATE-FORMAT", HttpStatus.BAD_REQUEST,
                    "日期筛选须为 yyyy-MM-dd");
        }
    }

    private static <T> ApiResponse<T> ok(T data) {
        return ApiResponse.success(data, TraceContext.current());
    }

    public record CreatePrivateTaskRequest(@NotBlank @Size(max = 100) String title,
                                           @Size(max = 2000) String requirement, String dueAt,String progressMode,java.math.BigDecimal progressPercent) { }
    public record UpdatePrivateTaskRequest(@Size(max = 100) String title,
                                           @Size(max = 2000) String requirement,
                                           boolean clearRequirement, String dueAt, boolean clearDueAt,String progressMode,java.math.BigDecimal progressPercent,boolean confirmIncomplete) { }
    public record UpdateProgressRequest(java.math.BigDecimal progressPercent, boolean restore,String progressMode,boolean confirmIncomplete) { }
}
