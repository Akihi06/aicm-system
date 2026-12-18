package com.aicm.task.application;

import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ProgressLedger {
    private final JdbcTemplate db;
    public ProgressLedger(JdbcTemplate db) { this.db=db; }

    public record Event(String oldMode,String newMode,Integer oldPercent,Integer newPercent,Instant at,boolean byMe) {}
    public record Counts(int total,int done) {
        public int percent(){return total==0?0:100*done/total;}
    }
    public void lockPrivate(String id,String owner) {
        db.queryForList("SELECT task_id FROM private_tasks WHERE task_id=? AND owner_id=? FOR UPDATE",id,owner);
    }
    public Counts counts(boolean shared,String id,String user) {
        String where=shared?"shared_id=? AND (assignee IS NULL OR assignee=?)":"private_id=?";
        return db.queryForObject("SELECT COUNT(*),COUNT(CASE WHEN done=TRUE THEN 1 END) FROM task_steps WHERE "+where,
                (rs,n)->new Counts(rs.getInt(1),rs.getInt(2)),shared?new Object[]{id,user}:new Object[]{id});
    }
    public static Integer integer(java.math.BigDecimal value){
        if(value==null) return null;
        if(value.signum()<0 || value.compareTo(java.math.BigDecimal.valueOf(100))>0 || value.stripTrailingZeros().scale()>0)
            throw new TaskException("PROGRESS-INVALID",HttpStatus.BAD_REQUEST,"进度必须是 0 到 100 的整数");
        return value.intValueExact();
    }
    public static void validate(String mode,Integer value) {
        if(!Set.of("MANUAL","SIMPLE","STEPS").contains(mode) || value!=null && (value<0 || value>100)
                || "SIMPLE".equals(mode) && !Objects.equals(value,0) && !Objects.equals(value,100))
            throw new TaskException("PROGRESS-INVALID",HttpStatus.BAD_REQUEST,"请检查进度模式和百分比，简单模式仅支持未完成或已完成");
    }
    public void check(boolean shared,String id,String user,String mode,Integer value,boolean confirmed){
        validate(mode,value);
        if("STEPS".equals(mode))
            throw new TaskException("PROGRESS-AUTO",HttpStatus.CONFLICT,"当前由子任务自动计算，请修改子任务或切换进度模式");
        if(Objects.equals(value,100) && !confirmed){
            var c=counts(shared,id,user);
            if(c.total()>c.done()) throw new TaskException("PROGRESS-CONFIRM",HttpStatus.CONFLICT,
                    "仍有未完成的子任务，请核对后确认完成");
        }
    }
    public void record(boolean shared,String id,String user,String actor,String oldMode,String mode,Integer before,Integer after) {
        if(!mode.equals(oldMode)){
            int saved=db.update(shared?"UPDATE task_executors SET progress_mode=? WHERE task_id=? AND user_id=?":
                    "UPDATE private_tasks SET progress_mode=? WHERE task_id=? AND owner_id=?",mode,id,user);
            if(saved!=1) throw new TaskException("PROGRESS-STALE",HttpStatus.CONFLICT,"分工或事项已更新，请刷新");
        } else if(Objects.equals(before,after)) return;
        db.update("""
            INSERT INTO progress_events(private_id,shared_id,user_id,actor_id,old_mode,new_mode,old_percent,new_percent)
            VALUES(?,?,?,?,?,?,?,?)
            """,shared?null:id,shared?id:null,user,actor,oldMode,mode,before,after);
    }
    public List<Event> history(boolean shared,String id,String user){
        return db.query("SELECT * FROM progress_events WHERE "+(shared?"shared_id":"private_id")+
                "=? AND user_id=? ORDER BY event_id DESC LIMIT 50",
                (r,i)->new Event(r.getString("old_mode"),r.getString("new_mode"),r.getObject("old_percent",Integer.class),
                r.getObject("new_percent",Integer.class),r.getTimestamp("created_at").toInstant(),user.equals(r.getString("actor_id"))),id,user);
    }
}
