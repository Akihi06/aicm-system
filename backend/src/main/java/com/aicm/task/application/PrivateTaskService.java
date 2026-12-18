package com.aicm.task.application;

import com.aicm.audit.AuditLog;

import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.PrivateTask;
import com.aicm.task.domain.TaskSource;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PrivateTaskService {
    private final AuditLog auditLog;
    private static final String CREATE_OPERATION = "CREATE_PRIVATE_TASK";
    private final PrivateTaskRepository repository;
    private final Clock clock;
    private final ProgressLedger ledger;

    @Autowired
    public PrivateTaskService(PrivateTaskRepository repository, AuditLog auditLog, ProgressLedger ledger) {
        this(repository, Clock.systemUTC(), auditLog,ledger);
    }

    PrivateTaskService(PrivateTaskRepository repository, Clock clock, AuditLog auditLog,ProgressLedger ledger) {
        this.ledger=ledger;
        this.auditLog = auditLog;
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public PrivateTask create(String ownerId, String idempotencyKey, String title, String requirement,
                              Instant dueAt, TaskSource source) {
        return create(ownerId,idempotencyKey,title,requirement,dueAt,source,null,null);
    }

    @Transactional
    public PrivateTask create(String ownerId,String idempotencyKey,String title,String requirement,
                              Instant dueAt,TaskSource source,String progressMode,Integer initial) {
        String mode=progressMode==null?"MANUAL":progressMode;
        int value=initial==null?0:initial;
        ProgressLedger.validate(mode,value);
        if(mode.equals("STEPS") && value!=0) throw new TaskException("PROGRESS-AUTO",HttpStatus.BAD_REQUEST,"新建事项还没有子任务，自动进度从 0% 开始");
        validateKey(idempotencyKey);
        validateContent(title, requirement);
        var existing = repository.findIdempotentResult(ownerId, CREATE_OPERATION, idempotencyKey);
        if (existing.isPresent()) {
            return get(ownerId, existing.get());
        }

        Instant now = clock.instant();
        TaskDeadline.validate(dueAt, now);
        now=now.truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        PrivateTask task = new PrivateTask(UUID.randomUUID().toString(), ownerId, title.trim(),
                normalize(requirement), dueAt, value, statusFor(value),
                source == null ? TaskSource.MANUAL : source, 0, now, now);
        try {
            // Reserve the key first. A concurrent replay must never insert a second task.
            repository.saveIdempotentResult(ownerId, CREATE_OPERATION, idempotencyKey, task.id(), now);
        } catch (DuplicateKeyException race) {
            String resultId = repository.findIdempotentResult(ownerId, CREATE_OPERATION, idempotencyKey)
                    .orElseThrow(() -> race);
            return get(ownerId, resultId);
        }
        repository.insert(task);
        auditLog.record(ownerId, "CREATED", "PRIVATE_TASK", task.id());
        ledger.record(false,task.id(),ownerId,ownerId,"MANUAL",mode,0,value);
        return mode.equals("MANUAL")?task:get(ownerId,task.id());
    }

    public List<PrivateTask> list(String ownerId, String keyword, ExecutionStatus status,
                                  Instant dueFrom, Instant dueTo) {
        return repository.findOwned(ownerId, keyword, status, dueFrom, dueTo);
    }

    public PrivateTask get(String ownerId, String taskId) {
        return repository.findOwned(taskId, ownerId)
                .orElseThrow(() -> new TaskException("TASK-404", HttpStatus.NOT_FOUND, "事项不存在或无权访问"));
    }

    @Transactional
    public PrivateTask update(String ownerId, String taskId, long expectedVersion, String title,
                              String requirement, boolean requirementProvided, Instant dueAt,
                              boolean dueAtProvided) {
        PrivateTask current = get(ownerId, taskId);
        String nextTitle = title == null ? current.title() : title;
        String nextRequirement = requirementProvided ? normalize(requirement) : current.requirement();
        Instant nextDueAt = dueAtProvided ? dueAt : current.dueAt();
        validateContent(nextTitle, nextRequirement);
        if(current.version()!=expectedVersion) throw conflict();
        if(current.title().equals(nextTitle.trim()) && java.util.Objects.equals(nextRequirement,current.requirement())
                && java.util.Objects.equals(nextDueAt,current.dueAt())) return current;
        if (!java.util.Objects.equals(nextDueAt, current.dueAt())) {
            TaskDeadline.validate(nextDueAt, clock.instant());
        }
        boolean updated = repository.updateContent(taskId, ownerId, expectedVersion, nextTitle.trim(),
                nextRequirement, nextDueAt, clock.instant());
        if (!updated) throw conflict();
        auditLog.record(ownerId, "UPDATED", "PRIVATE_TASK", taskId);
        return get(ownerId, taskId);
    }

    // Suggestions edit content only. A progress update must not invalidate a reviewed deadline.
    @Transactional
    public PrivateTask applySuggestion(String owner,String id,long base,String title,String requirement,
                                       boolean hasRequirement,Instant due,boolean hasDue) {
        PrivateTask task=get(owner,id);
        if(base<task.lastEditVersion() || base>task.version()) throw conflict();
        return update(owner,id,task.version(),title,requirement,hasRequirement,due,hasDue);
    }

    private static ExecutionStatus statusFor(int percent) {
        return percent==0 ? ExecutionStatus.NOT_STARTED : percent==100 ? ExecutionStatus.COMPLETED : ExecutionStatus.IN_PROGRESS;
    }

    @Transactional
    public PrivateTask progress(String owner,String id,long version,String requested,Integer percent,boolean restore,boolean confirmed) {
        ledger.lockPrivate(id,owner);
        var current=get(owner,id);
        if(current.version()!=version) throw conflict();
        String mode=requested==null?current.progressMode():requested;
        if(restore){
            if(current.status()!=ExecutionStatus.COMPLETED || requested!=null || percent!=null) throw conflict();
            percent=mode.equals("SIMPLE")?0:repository.resumePercent(id,owner);
        }
        if("STEPS".equals(mode)){
            if(requested==null || percent!=null) throw new TaskException("PROGRESS-AUTO",HttpStatus.CONFLICT,"请通过勾选子任务更新进度");
            percent=ledger.counts(false,id,owner).percent();
        } else {
            if(percent==null) throw new TaskException("PROGRESS-INPUT",HttpStatus.BAD_REQUEST,"请填写进度");
            ledger.check(false,id,owner,mode,percent,confirmed);
        }
        if(percent==current.progressPercent() && mode.equals(current.progressMode())) return current;
        if(!repository.updateProgress(id,owner,version,percent,statusFor(percent),clock.instant())) throw conflict();
        ledger.record(false,id,owner,owner,current.progressMode(),mode,current.progressPercent(),percent);
        return get(owner,id);
    }

    @Transactional
    public void syncSteps(String owner,String id){
        var task=get(owner,id);
        if("STEPS".equals(task.progressMode())) progress(owner,id,task.version(),"STEPS",null,false,false);
    }

    @Transactional
    public void delete(String ownerId, String taskId, long expectedVersion, boolean confirmed) {
        if (!confirmed) {
            throw new TaskException("TASK-DELETE-CONFIRM", HttpStatus.BAD_REQUEST, "删除事项前需要明确确认");
        }
        get(ownerId, taskId);
        if (!repository.delete(taskId, ownerId, expectedVersion)) throw conflict();
        auditLog.record(ownerId, "DELETED", "PRIVATE_TASK", taskId);
    }

    public List<MyTaskView> listMyTasks(String userId, String keyword, ExecutionStatus status,
                                        Instant dueFrom, Instant dueTo) {
        List<MyTaskView> result = new ArrayList<>();
        for (PrivateTask task : repository.findOwned(userId, keyword, status, dueFrom, dueTo)) {
            result.add(new MyTaskView(task.id(), "PRIVATE", task.title(), task.requirement(), task.dueAt(),
                    task.status(), task.progressPercent(), null, null, task.version(), task.createdAt(),
                    deadlineState(task.dueAt(), task.status()),null,null,null,task.progressMode(),task.lastEditVersion(),task.dueDate()));
        }
        for (PrivateTaskRepository.MyTaskItem task : repository.findAssignedShared(userId, keyword, status, dueFrom, dueTo)) {
            result.add(new MyTaskView(task.id(), task.source(), task.title(), task.requirement(), task.dueAt(),
                    task.status(), task.progressPercent(), task.spaceId(), task.spaceName(), null, task.createdAt(),
                    deadlineState(task.dueAt(), task.status()),null,null,null,task.progressMode(),null,task.dueDate()));
        }
        result.sort(Comparator.comparing(MyTaskView::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(MyTaskView::createdAt).thenComparing(MyTaskView::id));
        return List.copyOf(result);
    }

    private String deadlineState(Instant dueAt, ExecutionStatus status) {
        if (status == ExecutionStatus.COMPLETED) return "COMPLETED";
        if (dueAt == null) return "NO_DEADLINE";
        Instant now = clock.instant();
        if (dueAt.isBefore(now)) return "OVERDUE";
        return dueAt.isAfter(now.plusSeconds(86400)) ? "ACTIVE" : "DUE_SOON";
    }

    private static void validateContent(String title, String requirement) {
        if (title == null || title.isBlank() || title.trim().length() > 100) {
            throw new TaskException("TASK-TITLE-INVALID", HttpStatus.BAD_REQUEST, "标题需为 1 到 100 个字符");
        }
        if (requirement != null && requirement.length() > 2000) {
            throw new TaskException("TASK-REQUIREMENT-INVALID", HttpStatus.BAD_REQUEST, "要求不能超过 2000 个字符");
        }
    }

    private static void validateKey(String key) {
        try {
            UUID.fromString(key);
        } catch (Exception exception) {
            throw new TaskException("IDEMPOTENCY-KEY-INVALID", HttpStatus.BAD_REQUEST,
                    "Idempotency-Key 必须是 UUID");
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static TaskException conflict() {
        return new TaskException("TASK-409", HttpStatus.CONFLICT, "事项已被其他操作更新，请刷新后重试");
    }

    public record MyTaskView(String id, String source, String title, String requirement, Instant dueAt,
                             ExecutionStatus status, Integer progressPercent, String spaceId, String spaceName,
                             Long version, Instant createdAt, String deadlineState,
                             Long personalVersion,Integer teamSize,Integer teamDone,String progressMode,Long lastEditVersion,java.time.LocalDate dueDate) {
        public MyTaskView(String id,String source,String title,String requirement,Instant dueAt,ExecutionStatus status,
                          Integer progress,String space,String name,Long version,Instant created,String deadline) {
            this(id,source,title,requirement,dueAt,status,progress,space,name,version,created,deadline,null,null,null,"MANUAL",null,null);
        }
    }
}
