package com.aicm.space.application;

import com.aicm.task.application.ProgressLedger;
import com.aicm.audit.AuditLog;

import com.aicm.notification.domain.Notification;
import com.aicm.space.domain.*;
import com.aicm.task.domain.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CollaborationService {
    private final AuditLog auditLog;
    private final CollaborationRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ProgressLedger ledger;

    @Autowired
    public CollaborationService(CollaborationRepository repository, ObjectMapper objectMapper, AuditLog auditLog, ProgressLedger ledger) {
        this(repository, objectMapper, Clock.systemUTC(), auditLog,ledger);
    }

    CollaborationService(CollaborationRepository repository, ObjectMapper objectMapper, Clock clock, AuditLog auditLog, ProgressLedger ledger) {
        this.auditLog = auditLog;
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.ledger=ledger;
    }

    @Transactional
    public Space createSpace(String userId, String key, String name, String description) {
        requireBusinessUser(userId);
        validateKey(key);
        Optional<String> previous = repository.findIdempotentResult(userId, "CREATE_SPACE", key);
        if (previous.isPresent()) return getSpace(userId,previous.get()).space();
        String cleanName = required(name, 100, "空间名称");
        String cleanDescription = optional(description, 1000, "空间描述");
        Instant now = now();
        String username = repository.findUsername(userId).orElse("");
        Space space = new Space(id(), userId, cleanName, cleanDescription, SpaceStatus.ACTIVE, 0, now, now,
                userId, username, null, null);
        repository.insertSpace(space);
        repository.insertMember(new SpaceMember(id(), space.id(), userId, username, SpaceRole.SPACE_ADMIN, now, null));
        spaceChange(space.id(), userId, "CREATED", null, Map.of("name", space.name()));
        repository.insertIdempotentResult(userId, "CREATE_SPACE", key, space.id(), now);
        return space;
    }

    @Transactional(readOnly = true)
    public List<Space> listSpaces(String userId) { requireBusinessUser(userId); return repository.findSpacesForUser(userId); }

    @Transactional(readOnly = true)
    public SpaceDetails getSpace(String userId, String spaceId) {
        Space space = readableSpace(spaceId);
        requireMember(spaceId, userId);
        return new SpaceDetails(space, repository.findActiveMembers(spaceId));
    }

    @Transactional
    public Space updateSpace(String userId, String spaceId, long version, String key,
                             String name, String description, boolean descriptionSupplied) {
        validateKey(key);
        Optional<String> previous = repository.findIdempotentResult(userId, "UPDATE_SPACE", key);
        Space current = activeSpace(spaceId);
        requireAdmin(spaceId, userId);
        if (previous.isPresent()) {
            if (!spaceId.equals(previous.get())) throw conflict("KEY-REUSED", "请勿跨空间复用请求编号");
            return current;
        }
        String nextName = name == null ? current.name() : required(name, 100, "空间名称");
        String nextDescription = descriptionSupplied ? optional(description, 1000, "空间描述") : current.description();
        if (Objects.equals(nextName, current.name()) && Objects.equals(nextDescription, current.description())) {
            repository.insertIdempotentResult(userId, "UPDATE_SPACE", key, spaceId, now());
            return current;
        }
        Instant now = now();
        if (!repository.updateSpace(spaceId, version, nextName, nextDescription, now)) throw versionConflict("空间");
        spaceChange(spaceId,userId,"SPACE_UPDATED",new SpaceSnapshot(current.name(), current.description()),
                new SpaceSnapshot(nextName, nextDescription));
        String event = id();
        notifyMembers(spaceId, userId, event, "SPACE", spaceId,
                Map.of("type", "SPACE_UPDATED", "spaceName", nextName, "operatorId", userId));
        repository.insertIdempotentResult(userId, "UPDATE_SPACE", key, spaceId, now);
        return requireSpace(spaceId);
    }

    @Transactional
    public Space transfer(String actor, String id, long version, String action, String targetId) {
        Space space = activeSpace(id);
        SpaceMember member = requireMember(id,actor);
        if (space.version()!=version) throw versionConflict("空间");
        String admin = space.adminId();
        String target = space.transferTarget();
        String event;
        switch (action) {
            case "REQUEST" -> {
                if (!actor.equals(admin)) throw forbidden();
                if (target!=null) throw conflict("TRANSFER-PENDING","请先撤回现有转让");
                if (actor.equals(targetId) || targetId==null || requireMember(id,targetId).role()!=SpaceRole.MEMBER)
                    throw bad("TRANSFER-TARGET","请选择其他在场成员");
                target=targetId;
                event="TRANSFER_REQUESTED";
            }
            case "CANCEL", "REJECT", "ACCEPT" -> {
                if (target==null) throw conflict("TRANSFER-ENDED","转让已经结束");
                if ("CANCEL".equals(action)) {
                    if (!actor.equals(admin)) throw forbidden();
                    event="TRANSFER_CANCELLED";
                } else {
                    if (!actor.equals(target) || member.role()!=SpaceRole.MEMBER) throw forbidden();
                    event="TRANSFER_REJECTED";
                    if ("ACCEPT".equals(action)) {
                        if (!repository.changeRole(id,admin,SpaceRole.SPACE_ADMIN,SpaceRole.MEMBER)
                                || !repository.changeRole(id,target,SpaceRole.MEMBER,SpaceRole.SPACE_ADMIN))
                            throw versionConflict("空间成员");
                        repository.cancelPendingTakeover(id);
                        event="ADMIN_TRANSFERRED";
                    }
                }
            }
            default -> throw bad("TRANSFER-ACTION","未知转让操作");
        }
        if (!repository.setTransfer(id,version,"REQUEST".equals(action)?target:null)) throw versionConflict("空间");
        var info=Map.of("type",event,"spaceName",space.name(),"from",admin,"to",target,
                "username",repository.findUsername(target).orElse("成员"));
        spaceChange(id,actor,event,null,info);
        if ("ACCEPT".equals(action)) notifyMembers(id,actor,id(),"SPACE",id,info);
        else notifyOne(actor.equals(admin)?target:admin,id(),"SPACE",id,info);
        return requireSpace(id);
    }

    @Transactional
    public Space archive(String actor,String id,long version,boolean archive) {
        Space space=readableSpace(id);
        requireAdmin(id,actor);
        if (space.transferTarget()!=null) throw conflict("TRANSFER-PENDING","请先处理管理权转让");
        if (archive==(space.archivedAt()!=null) || !repository.setArchive(id,version,archive?now():null))
            throw versionConflict("空间");
        if (archive) repository.cancelPendingInvitations(id,now());
        String event=archive?"SPACE_ARCHIVED":"SPACE_RESTORED";
        var info=Map.of("type",event,"spaceName",space.name());
        spaceChange(id,actor,event,null,info);
        notifyMembers(id,actor,id(),"SPACE",id,info);
        return requireSpace(id);
    }

    @Transactional(readOnly=true)
    public CollaborationRepository.Impact impact(String actor, String id) {
        activeSpace(id);
        requireAdmin(id,actor);
        return repository.impact(id);
    }

    @Transactional
    public void dissolveSpace(String userId, String spaceId, long version, boolean confirmed,
                              CollaborationRepository.Impact supplied) {
        if (!confirmed) throw bad("SPACE-CONFIRM-REQUIRED", "必须确认解散影响");
        Space current=activeSpace(spaceId);
        requireAdmin(spaceId, userId);
        if (current.transferTarget()!=null) throw conflict("TRANSFER-PENDING","请先处理管理权转让");
        if (supplied==null || !current.name().equals(supplied.name())) throw bad("SPACE-NAME","请输入完整空间名称");
        if (!supplied.equals(repository.impact(spaceId))) throw conflict("SPACE-IMPACT","空间人数或事项已变化，请重新确认");
        Instant now = now();
        if (!repository.dissolveSpace(spaceId, version, now)) throw versionConflict("空间");
        spaceChange(spaceId,userId,"DISSOLVED",Map.of("status","ACTIVE"),Map.of("status","DISSOLVED"));
        repository.cancelPendingInvitations(spaceId, now);
        repository.deleteNotificationsForSpace(spaceId);
        repository.endAllMembers(spaceId, now);
        repository.deleteTasksForSpace(spaceId);
    }

    @Transactional(readOnly = true)
    public List<SpaceMember> listMembers(String userId, String spaceId) {
        readableSpace(spaceId);
        requireMember(spaceId, userId);
        return repository.findActiveMembers(spaceId);
    }

    @Transactional
    public void deputy(String actor,String spaceId,String user,boolean enabled) {
        Space space=activeSpace(spaceId);
        requireAdmin(spaceId,actor);
        if(!repository.setDeputy(spaceId,user,enabled)) throw versionConflict("成员身份");
        String type=enabled?"DEPUTY_GRANTED":"DEPUTY_REVOKED";
        var info=Map.of("type",type,"username",repository.findUsername(user).orElse("成员"),"spaceName",space.name());
        spaceChange(spaceId,actor,type,null,info);
        notifyMembers(spaceId,actor,id(),"SPACE",spaceId,info);
    }

    @Transactional
    public void removeMember(String userId, String spaceId, String memberId, boolean confirmed) {
        if (!confirmed) throw bad("SPACE-CONFIRM-REQUIRED", "移除成员前必须确认");
        activeSpace(spaceId);
        requireManager(spaceId, userId);
        SpaceMember target = requireMember(spaceId, memberId);
        if (target.deputy() && !userId.equals(memberId)) requireAdmin(spaceId,userId);
        if (userId.equals(memberId)) throw forbidden("请使用退出空间");
        if (target.role() == SpaceRole.SPACE_ADMIN) throw conflict("SPACE-ADMIN-IMMUTABLE", "不能移除当前空间管理员");
        if (!repository.endMember(spaceId, memberId, now())) throw conflict("SPACE-MEMBER-CHANGED", "成员状态已变化");
        spaceChange(spaceId,userId,"MEMBER_REMOVED",Map.of("memberId",memberId),null);
    }

    @Transactional
    public void leaveSpace(String userId,String spaceId,boolean confirmed) {
        if (!confirmed) throw bad("SPACE-CONFIRM-REQUIRED","退出空间前必须确认");
        Space space = readableSpace(spaceId);
        if (requireMember(spaceId,userId).role()==SpaceRole.SPACE_ADMIN)
            throw conflict("SPACE-ADMIN-IMMUTABLE","当前管理员须先转让管理权才能退出");
        if (!repository.endMember(spaceId,userId,now())) throw conflict("SPACE-MEMBER-CHANGED","成员状态已变化");
        spaceChange(spaceId,userId,"MEMBER_LEFT",Map.of("memberId",userId),null);
        notifyOne(space.adminId(),id(),"SPACE",spaceId,Map.of("type","MEMBER_LEFT","spaceName",space.name(),
                "username",repository.findUsername(userId).orElse("成员")));
    }

    @Transactional(readOnly=true)
    public List<SpaceInvitation> sentInvitations(String userId,String spaceId) {
        readableSpace(spaceId);
        requireManager(spaceId,userId);
        return repository.findInvitationsForSpace(spaceId);
    }

    @Transactional
    public void cancelInvitation(String userId,String spaceId,String invitationId) {
        activeSpace(spaceId);
        requireManager(spaceId,userId);
        SpaceInvitation invitation=requireInvitation(invitationId);
        if (!spaceId.equals(invitation.spaceId())) throw forbidden();
        if (!repository.respondInvitation(invitationId,invitation.inviteeId(),"CANCELLED",now()))
            throw conflict("SPACE-INVITATION-CHANGED","邀请已被处理，请刷新列表");
        spaceChange(spaceId,userId,"INVITATION_CANCELLED",Map.of("username",invitation.inviteeUsername()),null);
    }

    @Transactional
    public SpaceInvitation invite(String userId, String spaceId, String key, String account, String message) {
        validateKey(key);
        activeSpace(spaceId);
        requireManager(spaceId, userId);
        Optional<String> previous = repository.findIdempotentResult(userId, "INVITE_MEMBER", key);
        if (previous.isPresent()) {
            SpaceInvitation saved = requireInvitation(previous.get());
            if (!spaceId.equals(saved.spaceId())) throw conflict("KEY-REUSED", "请勿跨空间复用请求编号");
            return saved;
        }
        String username = required(account, 32, "受邀账号").toLowerCase(Locale.ROOT);
        String inviteeId = repository.findAccountId(username)
                .orElseThrow(() -> bad("SPACE-INVITEE-NOT-FOUND", "受邀账号不存在"));
        if (repository.isSystemAdmin(inviteeId)) throw forbidden();
        if (repository.hasActivePlatformRestriction(spaceId, inviteeId)) throw forbidden();
        if (repository.findActiveMember(spaceId, inviteeId).isPresent()) throw conflict("SPACE-ALREADY-MEMBER", "该用户已在空间中");
        Optional<SpaceInvitation> pending = repository.findPendingInvitation(spaceId, inviteeId);
        if (pending.isPresent()) {
            repository.insertIdempotentResult(userId, "INVITE_MEMBER", key, pending.get().id(), now());
            return pending.get();
        }
        Instant now = now();
        SpaceInvitation invitation = new SpaceInvitation(id(), spaceId, requireSpace(spaceId).name(), userId,
                inviteeId, username, optional(message, 200, "邀请说明"), InvitationStatus.PENDING, null, now);
        repository.insertInvitation(invitation);
        repository.insertIdempotentResult(userId, "INVITE_MEMBER", key, invitation.id(), now);
        notifyOne(inviteeId, id(), "INVITATION", invitation.id(),
                Map.of("type", "SPACE_INVITATION", "spaceId", spaceId, "spaceName", invitation.spaceName()));
        return invitation;
    }

    @Transactional(readOnly = true)
    public List<SpaceInvitation> listInvitations(String userId) { return repository.findPendingInvitationsForUser(userId); }

    @Transactional
    public SpaceInvitation respondInvitation(String userId, String invitationId, boolean accept) {
        SpaceInvitation invitation = requireInvitation(invitationId);
        if (!invitation.inviteeId().equals(userId)) throw forbidden();
        Space joining=activeSpace(invitation.spaceId());
        if (accept && repository.hasActivePlatformRestriction(invitation.spaceId(), userId)) throw forbidden();
        Instant now = now();
        String status = accept ? "ACCEPTED" : "REJECTED";
        if (!repository.respondInvitation(invitationId, userId, status, now)) throw conflict("SPACE-INVITATION-CHANGED", "邀请已被处理");
        if (accept) {
            try {
                repository.activateMember(new SpaceMember(id(), invitation.spaceId(), userId, invitation.inviteeUsername(),
                        SpaceRole.MEMBER, now, null));
            } catch (DataIntegrityViolationException exception) {
                throw conflict("SPACE-ALREADY-MEMBER", "该用户已在空间中");
            }
            if (repository.spaceExecutors(invitation.spaceId()).stream().anyMatch(e ->
                    e.userId().equals(userId) && e.suspended())) {
                notifyOne(joining.adminId(),id(),"SPACE",joining.id(),Map.of("type","REJOIN_REVIEW",
                        "username",invitation.inviteeUsername(),"spaceName",joining.name()));
            }
            spaceChange(invitation.spaceId(),userId,"MEMBER_JOINED",null,Map.of("memberId",userId));
        }
        return requireInvitation(invitationId);
    }

    @Transactional
    public TaskDetails createSharedTask(String userId, String key, String spaceId, String title,
                                        String requirement, Instant dueAt, ExecutionMode mode, List<String> executorIds) {
        return createSharedTask(userId,key,spaceId,title,requirement,dueAt,mode,executorIds,null);
    }

    @Transactional
    public TaskDetails createSharedTask(String userId, String key, String spaceId, String title,
                                        String requirement, Instant dueAt, ExecutionMode mode, List<String> executorIds, Map<String,Integer> workloads) {
        validateKey(key);
        activeSpace(spaceId);
        requireManager(spaceId, userId);
        Optional<String> previous = repository.findIdempotentResult(userId, "CREATE_SHARED_TASK", key);
        if (previous.isPresent()) {
            SharedTask saved = requireTask(previous.get());
            if (!spaceId.equals(saved.spaceId())) throw conflict("KEY-REUSED", "请勿跨空间复用请求编号");
            return details(saved);
        }
        validateTaskFields(title, requirement, dueAt);
        List<String> executors = validateExecutors(spaceId, mode, executorIds);
        Instant now = now();
        SharedTask task = new SharedTask(id(), userId, spaceId, title.trim(), optional(requirement, 2000, "事项要求"),
                dueAt, mode, ExecutionStatus.NOT_STARTED, 0, now, now);
        repository.insertTask(task);
        for (String executor : executors) repository.insertExecutor(new TaskExecutor(task.id(), executor,
                repository.findUsername(executor).orElse(""), ExecutionStatus.NOT_STARTED, null, null, 0));
        applyWorkloads(task.id(),executors,workloads);
        change(task.id(), userId, "CREATED", null, Map.of("title", task.title(), "executors", executors,
                "workloads",workloadSummary(workloads)));
        repository.insertIdempotentResult(userId, "CREATE_SHARED_TASK", key, task.id(), now);
        String event = id();
        for (String executor : executors) if (!executor.equals(userId)) notifyOne(executor, event, "TASK", task.id(),
                Map.of("type", "TASK_ASSIGNED", "taskId", task.id(), "title", task.title(), "spaceName",requireSpace(spaceId).name(),"username",repository.findUsername(userId).orElse("空间管理员")));
        return details(task);
    }

    @Transactional(readOnly = true)
    public List<TaskDetails> listTasks(String userId, String spaceId) {
        readableSpace(spaceId); requireMember(spaceId, userId);
        return taskList(spaceId);
    }

    private List<TaskDetails> taskList(String spaceId){
        var teams=repository.spaceExecutors(spaceId).stream().collect(java.util.stream.Collectors.groupingBy(TaskExecutor::taskId));
        return repository.findTasksForSpace(spaceId).stream()
                .map(t->new TaskDetails(t,teams.getOrDefault(t.id(),List.of()),deadlineState(t))).toList();
    }

    public record Snapshot(SpaceDetails current,List<TaskDetails> tasks,List<TaskComment> comments,List<TaskChangeRecord> changes){}
    @Transactional(readOnly=true)
    public Snapshot sync(String user,String id,String selected) {
        SpaceDetails current=getSpace(user,id);
        var tasks=taskList(id);
        boolean allowed=selected!=null && tasks.stream().anyMatch(t->t.task().id().equals(selected));
        return new Snapshot(current,tasks,allowed?repository.findComments(selected):List.of(),
                allowed?repository.findChanges(selected):List.of());
    }

    @Transactional(readOnly = true)
    public TaskDetails getTask(String userId, String taskId) {
        SharedTask task = requireTask(taskId); readableSpace(task.spaceId()); requireMember(task.spaceId(), userId);
        return details(task);
    }

    @Transactional(readOnly = true)
    public TaskDetails getEditableTask(String userId, String taskId) {
        SharedTask task = requireTask(taskId);
        activeSpace(task.spaceId());
        requireManager(task.spaceId(), userId);
        return details(task);
    }

    @Transactional
    public TaskDetails updateTask(String userId, String taskId, long version, String key,
                                  String title, String requirement, boolean requirementSupplied,
                                  Instant dueAt, boolean dueAtSupplied) {
        validateKey(key);
        Optional<String> previous = repository.findIdempotentResult(userId, "UPDATE_SHARED_TASK", key);
        SharedTask current = requireTask(taskId); activeSpace(current.spaceId()); requireManager(current.spaceId(), userId);
        if (previous.isPresent()) {
            if (!taskId.equals(previous.get())) throw conflict("KEY-REUSED", "请勿跨事项复用请求编号");
            return details(current);
        }
        String nextTitle = title == null ? current.title() : required(title, 100, "事项标题");
        String nextRequirement = requirementSupplied ? optional(requirement, 2000, "事项要求") : current.requirement();
        Instant nextDue = dueAtSupplied ? dueAt : current.dueAt();
        validateTaskFields(nextTitle, nextRequirement, Objects.equals(nextDue, current.dueAt()) ? null : nextDue);
        if (Objects.equals(nextTitle,current.title()) && Objects.equals(nextRequirement,current.requirement()) && Objects.equals(nextDue,current.dueAt())) {
            repository.insertIdempotentResult(userId, "UPDATE_SHARED_TASK", key, taskId, now());
            return details(current);
        }
        // A progress-only change does not invalidate a content edit or a pending AI suggestion.
        if (version != current.version() && repository.unchangedContent(taskId,version)) version=current.version();
        if (!repository.updateTask(taskId, version, nextTitle, nextRequirement, nextDue, current.overallStatus(), now())) throw versionConflict("事项");
        change(taskId,userId,"CONTENT_UPDATED",new TaskSnapshot(current.title(), current.requirement(), current.dueAt()),
                new TaskSnapshot(nextTitle, nextRequirement, nextDue));
        var changes = new java.util.ArrayList<String>();
        if (!Objects.equals(nextTitle,current.title())) changes.add("标题由「"+current.title()+"」改为「"+nextTitle+"」");
        if (!Objects.equals(nextRequirement,current.requirement())) changes.add("修改了要求");
        if (!Objects.equals(nextDue,current.dueAt())) changes.add("截止时间由"+deadlineText(current.dueAt())+"改为"+deadlineText(nextDue));
        notifyMembers(current.spaceId(),userId,id(),"TASK",taskId,Map.of(
                "type", Objects.equals(nextDue,current.dueAt())?"TASK_UPDATED":"DEADLINE_CHANGED",
                "taskId",taskId,"title",nextTitle,"changes",String.join("，",changes)));
        repository.insertIdempotentResult(userId, "UPDATE_SHARED_TASK", key, taskId, now());
        return details(requireTask(taskId));
    }

    @Transactional
    public void deleteTask(String userId, String taskId, long version, boolean confirmed) {
        if (!confirmed) throw bad("TASK-CONFIRM-REQUIRED", "删除事项前必须确认");
        SharedTask task=requireTask(taskId); activeSpace(task.spaceId()); requireManager(task.spaceId(),userId);
        if(!repository.deleteTask(taskId,version)) throw versionConflict("事项");
        auditLog.record(userId, "DELETED", "SHARED_TASK", taskId);
    }

    @Transactional
    public TaskDetails replaceExecutors(String userId,String taskId,long version,List<String> executorIds,String reason){
        return replaceExecutors(userId,taskId,version,executorIds,reason,null);
    }

    @Transactional
    public TaskDetails replaceExecutors(String userId,String taskId,long version,List<String> executorIds,String reason,ExecutionMode requestedMode){
        return replaceExecutors(userId,taskId,version,executorIds,reason,requestedMode,null);
    }

    @Transactional
    public TaskDetails replaceExecutors(String userId,String taskId,long version,List<String> executorIds,String reason,ExecutionMode requestedMode, Map<String,Integer> workloads) {
        SharedTask task=requireTask(taskId);activeSpace(task.spaceId());requireManager(task.spaceId(),userId);
        required(reason,300,"调整说明");
        ExecutionMode mode=requestedMode==null?task.executionMode():requestedMode;
        List<String> next=validateExecutors(task.spaceId(),mode,executorIds);
        List<TaskExecutor> before=repository.findExecutors(taskId);
        Map<String,TaskExecutor> old=new HashMap<>();before.forEach(e->old.put(e.userId(),e));
        for(TaskExecutor executor:before) if(!next.contains(executor.userId())) repository.archiveAndDeleteExecutor(taskId,executor.userId(),userId,now());
        for(String executor:next) if(!old.containsKey(executor)) repository.insertExecutor(new TaskExecutor(taskId,executor,repository.findUsername(executor).orElse(""),ExecutionStatus.NOT_STARTED,null,null,0));
        for (String retained:next) if(old.containsKey(retained) && old.get(retained).suspended())
            repository.resumeExecutor(taskId,retained);
        applyWorkloads(taskId,next,workloads);
        syncExecutors(userId,taskId);
        ExecutionStatus overall=calculateOverall(repository.findExecutors(taskId),mode);
        boolean updated=repository.updateTaskAssignment(taskId,version,mode,overall,now());
        if(!updated) throw versionConflict("事项");
        change(taskId,userId,"EXECUTORS_REPLACED",Map.of("executors",old.keySet(),"executionMode",task.executionMode(),
                "previousProgress",old.values().stream().map(e -> e.username()+" "+(e.progressPercent()==null?"进度待填":e.progressPercent()+"%")).collect(java.util.stream.Collectors.joining("、"))),
                Map.of("executors",next,"executionMode",mode,"reason",reason,"workloads",workloadSummary(workloads)));
        notifyMembers(task.spaceId(),userId,id(),"TASK",taskId,Map.of("type","TASK_EXECUTORS_CHANGED","taskId",taskId,"title",task.title(),"changes","更新了分工与工作量"));
        return details(requireTask(taskId));
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public TaskDetails updateOwnExecutionStatus(String userId,String taskId,long taskVersion,ExecutionStatus status,
                                                 Integer percent,boolean restore,Long personalVersion,String requested,boolean confirmed){
        // Serialize aggregation with assignment and membership changes before reading the latest versions.
        Space space=activeSpace(requireTask(taskId).spaceId());
        requireMember(space.id(),userId);
        SharedTask task=requireTask(taskId);
        TaskExecutor executor=repository.findExecutor(taskId,userId).orElseThrow(()->forbidden("当前用户不在执行名单中"));
        if(executor.suspended()) throw forbidden("原分工待管理员确认，暂不能更新进度");
        if(personalVersion!=null) {
            if (personalVersion!=executor.version()) throw conflict("PERSONAL-CONFLICT","你的进度已在其他页面更新，请核对最新进度后再操作");
            if(taskVersion!=task.version() && !repository.unchangedContent(taskId,taskVersion))
                throw conflict("ASSIGNMENT-CONFLICT","事项内容或分工已变化，请核对最新分工");
            taskVersion=task.version();
        }
        String mode=requested==null?executor.progressMode():requested;
        if ("STEPS".equals(mode)) {
            if(requested==null || status!=null || percent!=null || restore)
                throw conflict("PROGRESS-AUTO","请通过勾选子任务更新进度");
            percent=ledger.counts(true,taskId,userId).percent();
        }
        if ((status!=null?1:0) + (percent!=null?1:0) + (restore?1:0) != 1)
            throw bad("TASK-PROGRESS","请选择一种更新进度的方式");
        Integer resume = executor.resumePercent();
        if (restore) {
            if (executor.status()!=ExecutionStatus.COMPLETED) throw versionConflict("进度");
            if(requested!=null) throw bad("TASK-PROGRESS","还原时不能同时更改模式");
            percent="SIMPLE".equals(mode)?Integer.valueOf(0):resume;
            if (percent==null) status=ExecutionStatus.IN_PROGRESS;
        }
        if (percent!=null) {
            if (percent<0 || percent>100) throw bad("TASK-PROGRESS","进度应在 0 到 100 之间");
            status=percent==0 ? ExecutionStatus.NOT_STARTED :
                    percent==100 ? ExecutionStatus.COMPLETED : ExecutionStatus.IN_PROGRESS;
        } else if (status==ExecutionStatus.NOT_STARTED) percent=0;
        else if (status==ExecutionStatus.COMPLETED) percent=100;
        else if (executor.status()==ExecutionStatus.IN_PROGRESS) percent=executor.progressPercent();
        if(!"STEPS".equals(mode)) ledger.check(true,taskId,userId,mode,percent,confirmed);
        if (status==ExecutionStatus.COMPLETED && executor.status()!=ExecutionStatus.COMPLETED)
            resume=executor.progressPercent();
        Instant now=now();
        Instant started=status==ExecutionStatus.NOT_STARTED ? null : executor.startedAt();
        Instant completed=null;
        if(status==ExecutionStatus.IN_PROGRESS && started==null) started=now;
        if(status==ExecutionStatus.COMPLETED){if(started==null)started=now;completed=now;}
        if(!repository.updateExecutorStatus(taskId,userId,executor.version(),status,started,completed,percent,resume)) throw versionConflict("执行状态");
        ledger.record(true,taskId,userId,userId,executor.progressMode(),mode,executor.progressPercent(),percent);
        ExecutionStatus overall=calculateOverall(repository.findExecutors(taskId),task.executionMode());
        if(!repository.updateTaskStatus(taskId,taskVersion,overall,now)) throw versionConflict("事项");
        if(overall==ExecutionStatus.COMPLETED && task.overallStatus()!=overall && !userId.equals(space.adminId()))
            notifyOne(space.adminId(),id(),"TASK",taskId,Map.of("type","TEAM_DONE","title",task.title()));
        change(taskId,userId,"EXECUTION_STATUS",new ProgressSnapshot(executor.status(),executor.progressPercent()),new ProgressSnapshot(status,percent));
        return details(requireTask(taskId));
    }

    // Called inside the step or reassignment transaction while holding the space lock.
    private boolean syncExecutors(String actor,String taskId) {
        boolean changed=false;
        for(var ex:repository.findExecutors(taskId)){
            if(ex.suspended() || !"STEPS".equals(ex.progressMode())) continue;
            int value=ledger.counts(true,taskId,ex.userId()).percent();
            if(Objects.equals(value,ex.progressPercent())) continue;
            Instant time=now();
            var state=value==0?ExecutionStatus.NOT_STARTED:value==100?ExecutionStatus.COMPLETED:ExecutionStatus.IN_PROGRESS;
            Instant started=value==0?null:ex.startedAt()==null?time:ex.startedAt();
            if(!repository.updateExecutorStatus(taskId,ex.userId(),ex.version(),state,started,value==100?time:null,
                    value,value==100?ex.progressPercent():ex.resumePercent())) throw versionConflict("执行状态");
            ledger.record(true,taskId,ex.userId(),actor,"STEPS","STEPS",ex.progressPercent(),value);
            change(taskId,actor,"EXECUTION_STATUS",new ProgressSnapshot(ex.status(),ex.progressPercent()),
                    Map.of("status",state,"progressPercent",value,"executor",ex.username(),"automatic",true));
            changed=true;
        }
        return changed;
    }

    @Transactional
    public void syncSteps(String actor,String taskId){
        if(!syncExecutors(actor,taskId)) return;
        var task=requireTask(taskId);
        var overall=calculateOverall(repository.findExecutors(taskId),task.executionMode());
        if(!repository.updateTaskStatus(taskId,task.version(),overall,now())) throw versionConflict("事项");
        if(overall==ExecutionStatus.COMPLETED && task.overallStatus()!=overall){
            var admin=activeSpace(task.spaceId()).adminId();
            if(!actor.equals(admin)) notifyOne(admin,id(),"TASK",taskId,Map.of("type","TEAM_DONE","title",task.title()));
        }
    }

    @Transactional
    public TaskComment addComment(String userId,String taskId,String content,String replyTo){
        SharedTask task=requireTask(taskId);
        Space space=activeSpace(task.spaceId());
        SpaceMember author=requireMember(task.spaceId(),userId);
        TaskComment parent=replyTo==null ? null : repository.findComments(taskId).stream()
                .filter(c->replyTo.equals(c.id())).findFirst().orElseThrow(()->bad("COMMENT-REPLY","原评论不可用"));
        TaskComment comment=new TaskComment(id(),taskId,userId,author.username(),required(content,2000,"评论"),now(),replyTo);
        repository.insertComment(comment);
        Set<String> participants=new HashSet<>();
        participants.add(space.adminId());
        for(TaskExecutor e:repository.findExecutors(taskId)) if(!e.suspended()) participants.add(e.userId());
        String event=id();
        for(SpaceMember m:repository.findActiveMembers(space.id())) {
            if(m.userId().equals(userId)) continue;
            boolean mentioned=java.util.regex.Pattern.compile("(?<![a-zA-Z0-9_])@"+java.util.regex.Pattern.quote(m.username())+"(?![a-zA-Z0-9_])",java.util.regex.Pattern.CASE_INSENSITIVE)
                    .matcher(content).find();
            boolean reply=parent!=null && parent.authorId().equals(m.userId());
            if(!mentioned && !reply && !participants.contains(m.userId())) continue;
            notifyOne(m.userId(),event,"TASK",taskId,Map.of("type",mentioned?"MENTION":reply?"REPLY":"COMMENT",
                    "title",task.title(),"username",author.username(),"commentId",comment.id()));
        }
        return comment;
    }

    @Transactional(readOnly=true) public List<TaskComment> listComments(String userId,String taskId){SharedTask t=requireTask(taskId);readableSpace(t.spaceId());requireMember(t.spaceId(),userId);return repository.findComments(taskId);}
    @Transactional(readOnly=true) public List<TaskChangeRecord> listChanges(String userId,String taskId){SharedTask t=requireTask(taskId);readableSpace(t.spaceId());requireMember(t.spaceId(),userId);return repository.findChanges(taskId);}
    @Transactional(readOnly=true) public List<SpaceChangeRecord> listSpaceChanges(String userId,String spaceId){readableSpace(spaceId);requireMember(spaceId,userId);return repository.findSpaceChanges(spaceId);}

    @Transactional(readOnly=true)
    public NotificationPage listNotifications(String userId,int page,int size){
        return listNotifications(userId,page,size,false,"");
    }

    @Transactional
    public void markAllRead(String userId){repository.markAllRead(userId,now());}

    @Transactional(readOnly=true)
    public NotificationPage listNotifications(String userId,int page,int size,boolean unreadOnly,String type){
        int safePage=Math.max(1,page);int safeSize=Math.max(1,Math.min(100,size));
        long total = repository.countNotifications(userId, unreadOnly, type);
        var items = repository.findNotifications(userId, unreadOnly, type, safeSize, (long)(safePage-1)*safeSize);
        return new NotificationPage(items, safePage, safeSize, total, unreadCount(userId));
    }

    public long unreadCount(String userId) {
        return repository.countUnreadNotifications(userId);
    }

    @Transactional
    public Notification readNotification(String userId,String notificationId){
        Notification notification=repository.findNotification(userId, notificationId).orElseThrow(()->notFound("NOTIFICATION-NOT-FOUND","通知不存在"));
        if("SPACE".equals(notification.targetType())) requireMember(notification.targetId(),userId);
        if("TASK".equals(notification.targetType())){SharedTask task=requireTask(notification.targetId());requireMember(task.spaceId(),userId);}
        repository.markNotificationRead(notificationId,userId,now());
        return repository.findNotification(userId, notificationId).orElse(notification);
    }

    private TaskDetails details(SharedTask task){return new TaskDetails(task,repository.findExecutors(task.id()),deadlineState(task));}
    private String deadlineState(SharedTask task){if(task.dueAt()==null||task.overallStatus()==ExecutionStatus.COMPLETED)return "NONE";Instant current=now();if(task.dueAt().isBefore(current))return "OVERDUE";if(!task.dueAt().isAfter(current.plusSeconds(86400)))return "DUE_SOON";return "NORMAL";}
    private List<String> validateExecutors(String spaceId,ExecutionMode mode,List<String> ids){
        if(mode==null)throw bad("TASK-MODE-REQUIRED","必须选择执行方式");
        List<String> values=ids==null?List.of():ids.stream().filter(Objects::nonNull).distinct().toList();
        if((mode==ExecutionMode.SINGLE&&values.size()!=1)||(mode==ExecutionMode.MULTI&&values.size()<2))throw bad("TASK-EXECUTOR-COUNT","执行人数不符合执行方式");
        Set<String> members=new HashSet<>(repository.findActiveMembers(spaceId).stream().map(SpaceMember::userId).toList());
        if(!members.containsAll(values))throw bad("SPACE-MEMBER-INVALID","执行人员必须是当前空间成员");
        return values;
    }
    private ExecutionStatus calculateOverall(List<TaskExecutor> executors,ExecutionMode mode){
        if(executors.isEmpty())return ExecutionStatus.NOT_STARTED;
        if(mode==ExecutionMode.SINGLE)return executors.get(0).status();
        if(executors.stream().allMatch(e->e.status()==ExecutionStatus.COMPLETED))return ExecutionStatus.COMPLETED;
        if(executors.stream().anyMatch(e->e.status()!=ExecutionStatus.NOT_STARTED))return ExecutionStatus.IN_PROGRESS;
        return ExecutionStatus.NOT_STARTED;
    }
    private void validateTaskFields(String title,String requirement,Instant dueAt){required(title,100,"事项标题");optional(requirement,2000,"事项要求");com.aicm.task.application.TaskDeadline.validate(dueAt,now());}
    private void change(String taskId,String userId,String type,Object before,Object after){auditLog.record(userId, type, "SHARED_TASK", taskId);
        repository.insertChange(new TaskChangeRecord(id(),taskId,userId,repository.findUsername(userId).orElse(""),type,json(before),json(after),now()));}
    private void spaceChange(String spaceId,String userId,String type,Object before,Object after){auditLog.record(userId, type, "SPACE", spaceId);
        repository.insertSpaceChange(new SpaceChangeRecord(id(),spaceId,userId,repository.findUsername(userId).orElse(""),type,json(before),json(after),now()));}
    private static String deadlineText(Instant at) {
        return at==null ? "未设置" : java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(java.time.ZoneId.of("Asia/Shanghai")).format(at);
    }
    private void notifyMembers(String spaceId,String excluded,String event,String targetType,String targetId,Object payload){
        Object enriched = payload;
        if (payload instanceof Map<?,?> fields) {
            var details = new java.util.LinkedHashMap<String,Object>();
            fields.forEach((k,v) -> details.put(k.toString(),v));
            details.putIfAbsent("spaceName",requireSpace(spaceId).name());
            details.put("username",repository.findUsername(excluded).orElse("空间成员"));
            enriched = details;
        }
        for(SpaceMember m:repository.findActiveMembers(spaceId))
            if(!m.userId().equals(excluded)) notifyOne(m.userId(),event,targetType,targetId,enriched);
    }
    private void notifyOne(String recipient,String event,String targetType,String targetId,Object payload){repository.insertNotification(new Notification(id(),recipient,event,"UNREAD",null,targetType,targetId,json(payload),now()));}
    private String json(Object value){if(value==null)return null;try{return objectMapper.writeValueAsString(value);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private Space activeSpace(String id) {
        Space space = readableSpace(id);
        if (space.archivedAt()!=null) throw conflict("SPACE-ARCHIVED","空间已归档，仅可查看。请先恢复空间。");
        return space;
    }
    private Space readableSpace(String id){Space s=requireSpace(id);if(s.status()!=SpaceStatus.ACTIVE)throw conflict("SPACE-NOT-ACTIVE","共享空间已不可用");return s;}
    private Space requireSpace(String id){return repository.findSpace(id).orElseThrow(()->notFound("SPACE-NOT-FOUND","共享空间不存在"));}
    private SharedTask requireTask(String id){return repository.findTask(id).orElseThrow(()->notFound("TASK-NOT-FOUND","共享事项不存在"));}
    private SpaceInvitation requireInvitation(String id){return repository.findInvitation(id).orElseThrow(()->notFound("SPACE-INVITATION-NOT-FOUND","邀请不存在"));}
    private SpaceMember requireMember(String spaceId,String userId){requireBusinessUser(userId);return repository.findActiveMember(spaceId,userId).orElseThrow(this::forbidden);}
    private SpaceMember requireManager(String spaceId,String userId) {
        SpaceMember m=requireMember(spaceId,userId);
        if (m.role()!=SpaceRole.SPACE_ADMIN && !m.deputy()) throw forbidden();
        return m;
    }
    private SpaceMember requireAdmin(String spaceId,String userId){SpaceMember m=requireMember(spaceId,userId);if(m.role()!=SpaceRole.SPACE_ADMIN)throw forbidden();return m;}
    private void requireBusinessUser(String userId){if(repository.isSystemAdmin(userId))throw forbidden();}
    private String required(String value,int max,String label){if(value==null||value.trim().isEmpty())throw bad("VAL-400",label+"不能为空");String clean=value.trim();if(clean.length()>max)throw bad("VAL-400",label+"不能超过 "+max+" 个字符");return clean;}
    private String optional(String value,int max,String label){if(value==null)return null;String clean=value.trim();if(clean.length()>max)throw bad("VAL-400",label+"不能超过 "+max+" 个字符");return clean.isEmpty()?null:clean;}
    private void validateKey(String key){try{UUID.fromString(key);}catch(Exception e){throw bad("IDEMPOTENCY-KEY-INVALID","Idempotency-Key 必须是 UUID");}}
    private Instant now(){return Instant.now(clock);}
    private static String id(){return UUID.randomUUID().toString();}
    private CollaborationException forbidden(){return forbidden("没有执行此操作的权限");}
    private CollaborationException forbidden(String message){return new CollaborationException("AUTH-403",HttpStatus.FORBIDDEN,message);}
    private static CollaborationException bad(String code,String message){return new CollaborationException(code,HttpStatus.BAD_REQUEST,message);}
    private static CollaborationException conflict(String code,String message){return new CollaborationException(code,HttpStatus.CONFLICT,message);}
    private static CollaborationException notFound(String code,String message){return new CollaborationException(code,HttpStatus.NOT_FOUND,message);}
    private static CollaborationException versionConflict(String object){return conflict("VERSION-CONFLICT",object+"已被其他操作更新，请刷新后重试");}

    private record SpaceSnapshot(String name, String description) {}
    private record TaskSnapshot(String title, String requirement, Instant dueAt) {}

    private record ProgressSnapshot(ExecutionStatus status,Integer progressPercent) {}
    public record SpaceDetails(Space space,List<SpaceMember> members){}
    private String workloadSummary(Map<String,Integer> weights) {
        if (weights==null || weights.isEmpty()) return "默认等权";
        return weights.entrySet().stream().map(entry -> repository.findUsername(entry.getKey()).orElse("已离开成员")
                + " " + entry.getValue() + " 份").collect(java.util.stream.Collectors.joining("、"));
    }
    private void applyWorkloads(String task,List<String> ids,Map<String,Integer> weights) {
        if(weights==null) return;
        if(!weights.keySet().equals(new HashSet<>(ids)) ||
                weights.values().stream().anyMatch(n->n==null || n<1 || n>100))
            throw bad("TASK-WEIGHT","请为每位执行人设置 1 至 100 的整数工作量");
        weights.forEach((user,weight)->repository.setWorkload(task,user,weight));
    }

    public record TaskDetails(SharedTask task,List<TaskExecutor> executors,String deadlineDisplayState){
        @com.fasterxml.jackson.annotation.JsonProperty("averageProgress")
        public java.math.BigDecimal averageProgress() {
            if (executors.isEmpty() || executors.stream().anyMatch(e->e.progressPercent()==null)) return null;
            long sum = executors.stream().mapToLong(e->(long)e.progressPercent()*e.workload()).sum();
            long total = executors.stream().mapToLong(TaskExecutor::workload).sum();
            // Round down so a partially complete team never displays 100%.
            return java.math.BigDecimal.valueOf(sum).divide(java.math.BigDecimal.valueOf(total),
                    2, java.math.RoundingMode.DOWN);
        }
    }
    public record NotificationPage(List<Notification> items,int page,int size,long total,long unreadCount){}
}
