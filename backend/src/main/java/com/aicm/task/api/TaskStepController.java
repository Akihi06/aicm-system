package com.aicm.task.api;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.audit.AuditLog;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.CollaborationRepository;
import com.aicm.space.domain.SpaceRole;
import com.aicm.space.domain.SpaceStatus;
import com.aicm.task.application.TaskException;
import com.aicm.task.application.PrivateTaskService;
import com.aicm.space.application.CollaborationService;
import com.aicm.task.application.ProgressLedger;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/{kind:private-tasks|tasks}/{taskId}/steps")
public class TaskStepController {
    private final JdbcTemplate db;
    private final CollaborationRepository repo;
    private final AuditLog audit;
    private final PrivateTaskService personal;
    private final CollaborationService team;
    private final ProgressLedger ledger;
    public TaskStepController(JdbcTemplate db,CollaborationRepository repo,AuditLog audit,
                              PrivateTaskService personal,CollaborationService team,ProgressLedger ledger) {
        this.personal=personal; this.team=team; this.ledger=ledger;
        this.db=db; this.repo=repo; this.audit=audit;
    }
    public record Step(String id,String title,String assignee,boolean done,long version) {}
    public record Edit(String title,String assignee,Boolean done) {}
    private record Access(boolean manager,Set<String> executors,String column) {}

    private static TaskException denied(){
        return new TaskException("STEP-ACCESS",HttpStatus.FORBIDDEN,"没有这项子任务的操作权限");
    }
    private static TaskException conflict(){
        return new TaskException("STEP-STALE",HttpStatus.CONFLICT,"子任务已更新或删除，请刷新后再试");
    }
    private Access access(String user,String kind,String task,boolean write) {
        if("private-tasks".equals(kind)){
            String sql="SELECT task_id FROM private_tasks WHERE owner_id=? AND task_id=?"+(write?" FOR UPDATE":"");
            if(db.queryForList(sql,String.class,user,task).isEmpty()) throw denied();
            return new Access(true,Set.of(),"private_id");
        }
        var parent=repo.findTask(task).orElseThrow(TaskStepController::denied);
        var space=repo.findSpace(parent.spaceId()).orElseThrow(TaskStepController::denied);
        if(write && repo.findTask(task).isEmpty()) throw denied();
        if(space.status()!=SpaceStatus.ACTIVE || (write && space.archivedAt()!=null)) throw denied();
        var member=repo.findActiveMember(space.id(),user).orElseThrow(TaskStepController::denied);
        Set<String> executors=new HashSet<>(db.queryForList("""
            SELECT e.user_id FROM task_executors e JOIN space_members m ON m.user_id=e.user_id
            WHERE m.space_id=? AND m.ended_at IS NULL AND e.task_id=? AND e.suspended=FALSE
            """,String.class,space.id(),task));
        return new Access(member.deputy() || member.role()==SpaceRole.SPACE_ADMIN,executors,"shared_id");
    }
    private List<Step> list(Access access,String parent){
        return db.query("SELECT * FROM task_steps WHERE "+access.column()+"=? ORDER BY created_at,step_id",
            (r,i)->new Step(r.getString("step_id"),r.getString("title"),r.getString("assignee"),
                    r.getBoolean("done"),r.getLong("version")),parent);
    }
    private static String title(Edit body,Access a){
        if(body.title()==null || body.title().isBlank() || body.title().strip().length()>150 ||
                (body.assignee()!=null && !a.executors().contains(body.assignee())))
            throw new TaskException("STEP-INPUT",HttpStatus.BAD_REQUEST,"请填写 1 至 150 字的标题，并核对执行人");
        return body.title().strip();
    }
    private ApiResponse<?> response(Access a,String task){
        return ApiResponse.success(list(a,task),TraceContext.current());
    }

    private void sync(String user,String kind,String id){
        if("tasks".equals(kind)) team.syncSteps(user,id);
        else personal.syncSteps(user,id);
    }

    @GetMapping("/history")
    @Transactional(readOnly=true)
    public ApiResponse<?> history(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String kind,@PathVariable String taskId) {
        access(actor.id(),kind,taskId,false);
        return ApiResponse.success(ledger.history("tasks".equals(kind),taskId,actor.id()),TraceContext.current());
    }

    @GetMapping
    @Transactional(readOnly=true)
    public ApiResponse<?> read(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String kind,@PathVariable String taskId) {
        return response(access(actor.id(),kind,taskId,false),taskId);
    }
    @PostMapping
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<?> add(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String kind,@PathVariable String taskId,
                              @RequestBody Edit body) {
        Access a=access(actor.id(),kind,taskId,true);
        if(!a.manager()) throw denied();
        if(list(a,taskId).size()>=100) throw new TaskException("STEP-LIMIT",HttpStatus.BAD_REQUEST,"每条事项最多 100 个子任务");
        String id=UUID.randomUUID().toString();
        db.update("INSERT INTO task_steps(step_id,"+a.column()+",title,assignee) VALUES(?,?,?,?)",id,taskId,title(body,a),body.assignee());
        sync(actor.id(),kind,taskId);
        audit.record(actor.id(),"STEP_CREATED","TASK",taskId);
        return response(a,taskId);
    }
    @PatchMapping("/{id}")
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<?> update(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String kind,@PathVariable String taskId,
                                 @PathVariable String id,@RequestHeader("If-Match") long version,@RequestBody Edit body) {
        Access a=access(actor.id(),kind,taskId,true);
        Step step=list(a,taskId).stream().filter(x->x.id().equals(id)).findFirst().orElseThrow(TaskStepController::conflict);
        String where=" WHERE "+a.column()+"=? AND step_id=? AND version=?";
        int updated;
        if(body.done()!=null){
            if(body.title()!=null || body.assignee()!=null) throw denied();
            if(!a.manager() && (!a.executors().contains(actor.id()) ||
                    (step.assignee()!=null && !step.assignee().equals(actor.id())))) throw denied();
            updated=db.update("UPDATE task_steps SET done=?,version=version+1"+where,body.done(),taskId,id,version);
        } else {
            if(!a.manager()) throw denied();
            updated=db.update("UPDATE task_steps SET title=?,assignee=?,version=version+1"+where,title(body,a),body.assignee(),taskId,id,version);
        }
        if(updated!=1) throw conflict();
        sync(actor.id(),kind,taskId);
        audit.record(actor.id(),"STEP_UPDATED","TASK",taskId);
        return response(a,taskId);
    }
    @DeleteMapping("/{id}")
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApiResponse<?> delete(@AuthenticationPrincipal AccountPrincipal actor,@PathVariable String kind,@PathVariable String taskId,
                                 @PathVariable String id,@RequestHeader("If-Match") long version) {
        Access a=access(actor.id(),kind,taskId,true);
        if(!a.manager()) throw denied();
        if(db.update("DELETE FROM task_steps WHERE "+a.column()+"=? AND step_id=? AND version=?",taskId,id,version)!=1)
            throw conflict();
        sync(actor.id(),kind,taskId);
        audit.record(actor.id(),"STEP_DELETED","TASK",taskId);
        return response(a,taskId);
    }
}
