package com.aicm.space.application;

import com.aicm.audit.AuditLog;
import com.aicm.space.domain.*;
import com.aicm.notification.domain.Notification;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TakeoverService {
    static final Duration ABSENCE = Duration.ofDays(30);
    static final Duration NOTICE = Duration.ofDays(7);
    private final JdbcTemplate db;
    private final CollaborationRepository repo;
    private final AuditLog audit;
    private final ObjectMapper mapper;
    public TakeoverService(JdbcTemplate db,CollaborationRepository repo,AuditLog audit,ObjectMapper mapper){
        this.db=db; this.repo=repo; this.audit=audit; this.mapper=mapper;
    }
    private static CollaborationException reject(String msg){
        return new CollaborationException("TAKEOVER", HttpStatus.CONFLICT,msg);
    }
    private static CollaborationException forbidden(){
        return new CollaborationException("AUTH-403",HttpStatus.FORBIDDEN,"没有执行此操作的权限");
    }
    private Space space(String id){
        return repo.findSpace(id).filter(x->x.status()==SpaceStatus.ACTIVE).orElseThrow(TakeoverService::forbidden);
    }
    private SpaceMember member(String id,String user){
        return repo.findActiveMember(id,user).orElseThrow(TakeoverService::forbidden);
    }
    public record Opinion(String username,boolean support,String note){}
    public record Request(String id,String spaceId,String name,String applicant,String username,String reason,
                          Instant reviewAfter,List<Opinion> opinions,boolean eligible){}
    public record State(boolean mayApply,Request pending){}
    private boolean absent(Space s){ return absent(s,Instant.now()); }
    private boolean absent(Space s,Instant since){
        Timestamp login=db.queryForObject("SELECT MAX(created_at) FROM audit_events WHERE operator_id=? AND operation_type='LOGIN' AND outcome='SUCCESS'",Timestamp.class,s.adminId());
        Instant cutoff=since.minus(ABSENCE);
        return !s.createdAt().isAfter(cutoff) && !member(s.id(),s.adminId()).joinedAt().isAfter(cutoff)
                && (login==null || !login.toInstant().isAfter(cutoff));
    }
    private Request pending(Space s){
        return db.query("""
            SELECT r.*,a.username FROM space_takeovers r JOIN accounts a ON a.account_id=r.applicant
            JOIN space_members m ON m.membership_id=r.applicant_membership AND m.ended_at IS NULL
            WHERE r.space_id=? AND r.state='PENDING' AND r.owner_id=?
            """,(rs,i)->{
            String id=rs.getString("request_id");
            List<Opinion> opinions=db.query("""
                SELECT a.username,o.support,o.note FROM takeover_opinions o
                JOIN space_members m ON m.membership_id=o.membership_id AND m.ended_at IS NULL
                JOIN accounts a ON a.account_id=m.user_id WHERE o.request_id=? ORDER BY a.username
                """,(r,n)->new Opinion(r.getString(1),r.getBoolean(2),r.getString(3)),id);
            return new Request(id,s.id(),s.name(),rs.getString("applicant"),rs.getString("username"),
                    rs.getString("reason"),rs.getTimestamp("review_after").toInstant(),opinions,absent(s,rs.getTimestamp("created_at").toInstant()));
        },s.id(),s.adminId()).stream().findFirst().orElse(null);
    }
    @Transactional(readOnly=true)
    public State state(String actor,String id){
        Space s=space(id);
        member(id,actor);
        Request request=pending(s);
        return new State(request==null && !actor.equals(s.adminId()) && absent(s),request);
    }
    @Transactional(readOnly=true)
    public List<Request> queue(){
        return db.queryForList("""
            SELECT DISTINCT r.space_id FROM space_takeovers r JOIN spaces s ON s.space_id=r.space_id
            WHERE r.state='PENDING' AND s.status='ACTIVE'
            """,String.class).stream().map(this::space).map(this::pending).filter(Objects::nonNull).toList();
    }
    @Transactional
    public void submit(String actor,String id,String action,String requestId,String note){
        Space s=space(id);
        SpaceMember m=member(id,actor);
        Request r=pending(s);
        if ("APPLY".equals(action)){
            if (actor.equals(s.adminId())) throw forbidden();
            if(r!=null || !absent(s)) throw reject("已有人申请或管理员未达到连续 30 天未登录条件");
            String reason=text(note,500);
            Instant now=Instant.now();
            String rid=UUID.randomUUID().toString();
            db.update("""
                INSERT INTO space_takeovers(request_id,space_id,owner_id,applicant,applicant_membership,
                  reason,created_at,review_after,state) VALUES(?,?,?,?,?,?,?,?,'PENDING')
                """,rid,id,s.adminId(),actor,m.id(),reason,Timestamp.from(now),Timestamp.from(now.plus(NOTICE)));
            publish(actor,s,"TAKEOVER_REQUESTED",m.username());
            return;
        }
        if(r==null || !r.id().equals(requestId)) throw reject("申请已结束，请刷新");
        if("CANCEL".equals(action)){
            if(!actor.equals(s.adminId()) && !actor.equals(r.applicant())) throw forbidden();
            close(actor,s,r,"CANCELLED","管理员终止或本人撤回");
        }else{
            if(actor.equals(r.applicant()) || !Set.of("SUPPORT","OBJECT").contains(action)) throw forbidden();
            db.update("""
                INSERT INTO takeover_opinions(request_id,membership_id,support,note) VALUES(?,?,?,?)
                ON DUPLICATE KEY UPDATE support=VALUES(support),note=VALUES(note)
                """,r.id(),m.id(),"SUPPORT".equals(action),text(note,300));
            audit.record(actor,"TAKEOVER_OPINION","SPACE",id);
        }
    }
    private String text(String value,int max){
        if(value==null || value.isBlank() || value.strip().length()>max) throw reject("请填写 1 至 "+max+" 字的说明");
        return value.strip();
    }
    @Transactional
    public void review(String reviewer,String id,String requestId,boolean approve,String reason){
        Space s=space(id);
        Request r=pending(s);
        if(r==null || !r.id().equals(requestId)) throw reject("空间或接任人身份已变化");
        if (approve){
            if(reviewer.equals(r.applicant()) || reviewer.equals(s.adminId())) throw forbidden();
            if(!r.eligible()) throw reject("主管理员近期已登录，不能批准接管");
            if(Instant.now().isBefore(r.reviewAfter())) throw reject("尚处于七天公示期");
            if(!repo.changeRole(id,s.adminId(),SpaceRole.SPACE_ADMIN,SpaceRole.MEMBER)
              || !repo.changeRole(id,r.applicant(),SpaceRole.MEMBER,SpaceRole.SPACE_ADMIN)
              || !repo.setTransfer(id,s.version(),null)) throw reject("成员状态已改变");
        }
        close(reviewer,s,r,approve?"APPROVED":"REJECTED",text(reason,500));
    }
    private void close(String actor,Space s,Request r,String result,String reason){
        if(db.update("""
            UPDATE space_takeovers SET state=?,reviewer=?,decision_reason=?,decided_at=CURRENT_TIMESTAMP(3)
              WHERE request_id=? AND state='PENDING'
            """,result,actor,reason,r.id())!=1) throw reject("申请已处理");
        publish(actor,s,"TAKEOVER_"+result,r.username());
    }
    private void publish(String actor,Space s,String type,String applicant){
        try {
            Instant now=Instant.now();
            String body=mapper.writeValueAsString(Map.of("type",type,"username",applicant,"spaceName",s.name()));
            String event=UUID.randomUUID().toString();
            repo.insertSpaceChange(new SpaceChangeRecord(event,s.id(),actor,"",type,null,body,now));
            audit.record(actor,type,"SPACE",s.id());
            for(SpaceMember m:repo.findActiveMembers(s.id()))
                repo.insertNotification(new Notification(UUID.randomUUID().toString(),m.userId(),event,"UNREAD",null,"SPACE",s.id(),body,now));
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new IllegalStateException(ex);}
    }
}
