package com.aicm.governance;

import com.aicm.task.application.TaskException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GovernanceService {
    private final JdbcTemplate jdbc; private final ObjectMapper json; private final Clock clock;
    @Autowired public GovernanceService(JdbcTemplate jdbc,ObjectMapper json){this(jdbc,json,Clock.systemUTC());}
    GovernanceService(JdbcTemplate jdbc,ObjectMapper json,Clock clock){this.jdbc=jdbc;this.json=json;this.clock=clock;}

    public Map<String,Object> me(String userId){return Map.of("systemAdmin",isAdmin(userId));}
    public List<Map<String,Object>> myReports(String userId){return jdbc.queryForList("""
            SELECT report_id,target_type,target_id,category,expected_action,priority,report_status,actual_action,review_reason,created_at,reviewed_at
            FROM governance_reports WHERE reporter_id=? ORDER BY created_at DESC
            """,userId);}
    public List<Map<String,Object>> myActions(String userId){return jdbc.queryForList("""
            SELECT a.action_id,a.report_id,a.action_type,a.action_status,a.result_text,a.created_at,a.updated_at,
                   p.appeal_id,p.appeal_status,p.recovery_result
            FROM moderation_actions a LEFT JOIN governance_appeals p ON p.action_id=a.action_id
            WHERE a.affected_user_id=? ORDER BY a.created_at DESC
            """,userId);}

    @Transactional
    public Map<String,Object> submitReport(String userId,String spaceId,String targetType,String targetId,String category,
                                           String description,String expectedAction,byte[] attachment,String mediaType){
        Instant now=clock.instant();
        Timestamp restricted=jdbc.queryForObject("SELECT report_restricted_until FROM accounts WHERE account_id=?",Timestamp.class,userId);
        if(restricted!=null&&restricted.toInstant().isAfter(now))throw forbidden("当前账号暂时不能提交举报");
        Integer eligible=jdbc.queryForObject("SELECT COUNT(*) FROM space_members WHERE space_id=? AND user_id=? AND (ended_at IS NULL OR ended_at>=?)",Integer.class,spaceId,userId,Timestamp.from(now.minusSeconds(7*24*3600)));
        if(eligible==null||eligible==0)throw forbidden("仅当前成员或离开未满7天的原成员可举报");
        String type=upper(targetType);if(!List.of("SPACE","MEMBER","TASK","COMMENT").contains(type))throw bad("REPORT-TARGET","举报对象类型不合法");
        if(description==null||description.trim().length()<10||description.trim().length()>1000)throw bad("REPORT-DESCRIPTION","举报说明需为10到1000个字符");
        if(attachment!=null&&(attachment.length>5*1024*1024||!List.of("image/png","image/jpeg").contains(mediaType)))throw bad("REPORT-ATTACHMENT","附件须为小于5MB的PNG或JPG");
        List<Map<String,Object>> duplicate=jdbc.queryForList("SELECT * FROM governance_reports WHERE reporter_id=? AND target_type=? AND target_id=? AND report_status='PENDING' LIMIT 1",userId,type,targetId);
        if(!duplicate.isEmpty())return publicReport(duplicate.get(0));
        Target target=target(spaceId,type,targetId);if(userId.equals(target.affectedUserId))throw bad("REPORT-SELF","不能举报本人");
        int pending=jdbc.queryForObject("SELECT COUNT(*) FROM governance_reports WHERE target_type=? AND target_id=? AND report_status='PENDING'",Integer.class,type,targetId);
        boolean urgent="ILLEGAL".equalsIgnoreCase(category)||"SPACE".equals(type)||pending>=2;
        String reason=urgent?("SPACE".equals(type)?"举报对象为整个空间":pending>=2?"同一目标待审举报已达到3条":"类别为违法违规"):"普通业务举报";
        String id=id();jdbc.update("""
                INSERT INTO governance_reports(report_id,reporter_id,space_id,target_type,target_id,category,description_text,expected_action,priority,priority_reason,evidence_snapshot_json,evidence_attachment,evidence_media_type,report_status,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'PENDING',?,?)
                """,id,userId,spaceId,type,targetId,upper(category),description.trim(),upper(expectedAction),urgent?"URGENT":"NORMAL",reason,write(target.snapshot),attachment,mediaType,ts(now),ts(now));
        audit(userId,"REPORT_SUBMITTED","REPORT",id,"用户主动提交举报",Map.of("priority",urgent?"URGENT":"NORMAL"));
        return publicReport(jdbc.queryForMap("SELECT * FROM governance_reports WHERE report_id=?",id));
    }

    public List<Map<String,Object>> pendingReports(String adminId){requireAdmin(adminId);return jdbc.queryForList("""
            SELECT r.*,(SELECT COUNT(*) FROM governance_reports x WHERE x.target_type=r.target_type AND x.target_id=r.target_id AND x.report_status='PENDING') AS same_target_count
            FROM governance_reports r WHERE r.report_status='PENDING' ORDER BY FIELD(r.priority,'URGENT','NORMAL'),r.created_at
            """);}
    @Transactional public Map<String,Object> adjustPriority(String adminId,String reportId,String priority,String reason){requireAdmin(adminId);if(reason==null||reason.isBlank())throw bad("REVIEW-REASON","调整优先级必须填写理由");int n=jdbc.update("UPDATE governance_reports SET priority=?,priority_reason=?,updated_at=? WHERE report_id=? AND report_status='PENDING'",upper(priority),reason.trim(),ts(clock.instant()),reportId);if(n!=1)throw conflict("举报已不在待审核状态");audit(adminId,"REPORT_PRIORITY_CHANGED","REPORT",reportId,reason,Map.of("priority",upper(priority)));return jdbc.queryForMap("SELECT * FROM governance_reports WHERE report_id=?",reportId);}

    @Transactional
    public Map<String,Object> review(String adminId,String reportId,String decision,String action,String reason,boolean malicious,Integer restrictionDays,String maliciousEvidence){
        requireAdmin(adminId);if(reason==null||reason.isBlank())throw bad("REVIEW-REASON","审核理由不能为空");Map<String,Object> r=requirePending(reportId);Instant now=clock.instant();String d=upper(decision);String actual="NONE";
        if("REJECT".equals(d)){
            if(malicious){if(maliciousEvidence==null||maliciousEvidence.isBlank()||restrictionDays==null||restrictionDays<1||restrictionDays>7)throw bad("MALICIOUS-EVIDENCE","恶意举报认定须填写依据和1至7天限制");String actionId=id();Instant until=now.plusSeconds(restrictionDays*24L*3600);jdbc.update("UPDATE accounts SET report_restricted_until=? WHERE account_id=?",ts(until),r.get("reporter_id"));jdbc.update("INSERT INTO moderation_actions(action_id,report_id,affected_user_id,action_type,action_status,pre_state_json,result_text,created_at,updated_at) VALUES(?,?,?,'RESTRICT_REPORTING','ACTIVE',?,?,?,?)",actionId,reportId,r.get("reporter_id"),write(Map.of("restrictedUntil","")),"限制举报至"+until,ts(now),ts(now));actual="RESTRICT_REPORTING";notifyUser((String)r.get("reporter_id"),"MODERATION",actionId,"举报被驳回，并因恶意举报受到临时提交限制");}
            if(jdbc.update("UPDATE governance_reports SET report_status='REJECTED',reviewer_id=?,review_reason=?,actual_action=?,malicious_report=?,reviewed_at=?,updated_at=? WHERE report_id=? AND report_status='PENDING'",adminId,reason,actual,malicious,ts(now),ts(now),reportId)!=1)throw conflict("举报已被处理");
        }else if("APPROVE".equals(d)){
            actual=applyAction(r,upper(action),now);if(jdbc.update("UPDATE governance_reports SET report_status='APPROVED',reviewer_id=?,review_reason=?,actual_action=?,target_state_at_review=?,reviewed_at=?,updated_at=? WHERE report_id=? AND report_status='PENDING'",adminId,reason,actual,"SNAPSHOT_VERIFIED",ts(now),ts(now),reportId)!=1)throw conflict("举报已被处理");notifyUser((String)r.get("reporter_id"),"REPORT_RESULT",reportId,"举报已审核通过，实际处置："+actual);
        }else throw bad("REVIEW-DECISION","审核决定不合法");
        audit(adminId,"REPORT_REVIEWED","REPORT",reportId,reason,Map.of("decision",d,"action",actual));return jdbc.queryForMap("SELECT * FROM governance_reports WHERE report_id=?",reportId);
    }

    @Transactional public Map<String,Object> appeal(String userId,String actionId,String reason,byte[] attachment,String mediaType){
        if(reason==null||reason.trim().length()<10||reason.trim().length()>1000)throw bad("APPEAL-REASON","申诉理由需为10到1000个字符");Map<String,Object>a=jdbc.queryForMap("SELECT * FROM moderation_actions WHERE action_id=?",actionId);if(!userId.equals(a.get("affected_user_id")))throw forbidden("仅处置直接影响对象可申诉");Instant created=((Timestamp)a.get("created_at")).toInstant();if(created.plusSeconds(7*24*3600).isBefore(clock.instant()))throw bad("APPEAL-EXPIRED","申诉期限已超过7天");Integer exists=jdbc.queryForObject("SELECT COUNT(*) FROM governance_appeals WHERE action_id=?",Integer.class,actionId);if(exists!=null&&exists>0)throw conflict("同一处置只能申诉一次");if(attachment!=null&&(attachment.length>5*1024*1024||!List.of("image/png","image/jpeg").contains(mediaType)))throw bad("APPEAL-ATTACHMENT","附件须为小于5MB的PNG或JPG");String id=id();Instant now=clock.instant();jdbc.update("INSERT INTO governance_appeals(appeal_id,action_id,appellant_id,reason_text,attachment,attachment_media_type,appeal_status,created_at,updated_at) VALUES(?,?,?,?,?,?,'PENDING',?,?)",id,actionId,userId,reason.trim(),attachment,mediaType,ts(now),ts(now));audit(userId,"APPEAL_SUBMITTED","APPEAL",id,"用户提交申诉",Map.of("actionId",actionId));return jdbc.queryForMap("SELECT appeal_id,action_id,reason_text,appeal_status,created_at FROM governance_appeals WHERE appeal_id=?",id);}
    public List<Map<String,Object>> pendingAppeals(String adminId){requireAdmin(adminId);return jdbc.queryForList("""
            SELECT p.appeal_id,p.action_id,p.appellant_id,p.reason_text,p.appeal_status,p.created_at,a.action_type,a.result_text,r.reviewer_id AS original_reviewer,r.evidence_snapshot_json,r.review_reason AS original_reason
            FROM governance_appeals p JOIN moderation_actions a ON a.action_id=p.action_id JOIN governance_reports r ON r.report_id=a.report_id WHERE p.appeal_status='PENDING' ORDER BY p.created_at
            """);}
    @Transactional public Map<String,Object> reviewAppeal(String adminId,String appealId,String decision,String reason){requireAdmin(adminId);if(reason==null||reason.isBlank())throw bad("APPEAL-REVIEW-REASON","复核理由不能为空");Map<String,Object> row=jdbc.queryForMap("""
            SELECT p.*,a.action_type,a.pre_state_json,a.report_id,r.reviewer_id AS original_reviewer,r.space_id,r.target_id,r.target_type
            FROM governance_appeals p JOIN moderation_actions a ON a.action_id=p.action_id JOIN governance_reports r ON r.report_id=a.report_id WHERE p.appeal_id=?
            """,appealId);if(!"PENDING".equals(row.get("appeal_status")))throw conflict("申诉已复核");if(adminId.equals(row.get("original_reviewer")))throw forbidden("原审核人不能复核本案申诉");String d=upper(decision);if(!List.of("UPHOLD","ADJUST","REVOKE").contains(d))throw bad("APPEAL-DECISION","复核决定不合法");String recovery="原处置继续有效";if(!"UPHOLD".equals(d))recovery=restore(row);String terminal="UPHOLD".equals(d)?"UPHELD":"ADJUST".equals(d)?"ADJUSTED":"REVOKED";Instant now=clock.instant();if(jdbc.update("UPDATE governance_appeals SET appeal_status=?,reviewer_id=?,review_reason=?,recovery_result=?,reviewed_at=?,updated_at=? WHERE appeal_id=? AND appeal_status='PENDING'",terminal,adminId,reason,recovery,ts(now),ts(now),appealId)!=1)throw conflict("申诉已复核");String actionStatus="REVOKE".equals(d)?"REVOKED":"ADJUST".equals(d)?"ADJUSTED":"ACTIVE";jdbc.update("UPDATE moderation_actions SET action_status=?,updated_at=? WHERE action_id=?",actionStatus,ts(now),row.get("action_id"));notifyUser((String)row.get("appellant_id"),"APPEAL_RESULT",appealId,"申诉复核结果："+terminal+"；"+recovery);audit(adminId,"APPEAL_REVIEWED","APPEAL",appealId,reason,Map.of("decision",terminal,"recovery",recovery));return jdbc.queryForMap("SELECT appeal_id,appeal_status,review_reason,recovery_result,reviewed_at FROM governance_appeals WHERE appeal_id=?",appealId);}

    private String applyAction(Map<String,Object> r,String requested,Instant now){String type=(String)r.get("target_type"),target=(String)r.get("target_id"),space=(String)r.get("space_id");Target t=target(space,type,target);String action=requested;String result;Map<String,Object> pre=t.snapshot;String actionId=id();
        if("TASK".equals(type)&&"HIDE_CONTENT".equals(action)){jdbc.update("UPDATE shared_tasks SET moderation_status='HIDDEN' WHERE task_id=?",target);result="共享事项已屏蔽";}
        else if("COMMENT".equals(type)&&"HIDE_CONTENT".equals(action)){jdbc.update("UPDATE task_comments SET moderation_status='HIDDEN' WHERE comment_id=?",target);result="评论已屏蔽";}
        else if("MEMBER".equals(type)&&"REMOVE_MEMBER".equals(action)){String role=String.valueOf(t.snapshot.get("role"));if("SPACE_ADMIN".equals(role))throw bad("GOV-ACTION","空间管理员违规应关闭空间");jdbc.update("UPDATE space_members SET ended_at=? WHERE space_id=? AND user_id=? AND ended_at IS NULL",ts(now),space,target);jdbc.update("UPDATE space_invitations SET status='CANCELLED',responded_at=? WHERE space_id=? AND invitee_id=? AND status='PENDING'",ts(now),space,target);result="成员已移出并限制重新加入";}
        else if("CLOSE_SPACE".equals(action)){pre=new LinkedHashMap<>(pre);pre.put("activeMembers",jdbc.queryForList("SELECT user_id,role FROM space_members WHERE space_id=? AND ended_at IS NULL",space));jdbc.update("UPDATE spaces SET status='CLOSED',version=version+1,updated_at=? WHERE space_id=? AND status='ACTIVE'",ts(now),space);jdbc.update("UPDATE space_members SET ended_at=? WHERE space_id=? AND ended_at IS NULL",ts(now),space);jdbc.update("UPDATE space_invitations SET status='CANCELLED',responded_at=? WHERE space_id=? AND status='PENDING'",ts(now),space);result="共享空间已关闭";action="CLOSE_SPACE";}
        else if("NO_ACTION".equals(action)){result="对象已失效，无进一步处置";}
        else throw bad("GOV-ACTION","实际处置与举报对象不匹配");
        jdbc.update("INSERT INTO moderation_actions(action_id,report_id,affected_user_id,action_type,action_status,pre_state_json,result_text,created_at,updated_at) VALUES(?,?,?,?,'ACTIVE',?,?,?,?)",actionId,r.get("report_id"),t.affectedUserId,action,write(pre),result,ts(now),ts(now));if("REMOVE_MEMBER".equals(action))jdbc.update("INSERT INTO member_platform_restrictions(restriction_id,space_id,user_id,action_id,active,created_at) VALUES(?,?,?,?,TRUE,?)",id(),space,target,actionId,ts(now));if(t.affectedUserId!=null)notifyUser(t.affectedUserId,"MODERATION",actionId,result+"，可在7天内申诉");return action;}
    private String restore(Map<String,Object> row){String type=(String)row.get("action_type"),target=(String)row.get("target_id"),space=(String)row.get("space_id");if("HIDE_CONTENT".equals(type)){if("TASK".equals(row.get("target_type")))jdbc.update("UPDATE shared_tasks SET moderation_status='VISIBLE' WHERE task_id=?",target);else jdbc.update("UPDATE task_comments SET moderation_status='VISIBLE' WHERE comment_id=?",target);return "内容已恢复显示";}if("REMOVE_MEMBER".equals(type)){jdbc.update("UPDATE member_platform_restrictions SET active=FALSE,revoked_at=? WHERE action_id=? AND active=TRUE",ts(clock.instant()),row.get("action_id"));Integer active=jdbc.queryForObject("SELECT COUNT(*) FROM spaces WHERE space_id=? AND status='ACTIVE'",Integer.class,space);if(active!=null&&active>0){jdbc.update("UPDATE space_members SET ended_at=NULL WHERE space_id=? AND user_id=?",space,row.get("appellant_id"));return "限制已解除，成员关系已恢复";}return "限制已解除，但空间当前不可用，成员关系无法恢复";}if("CLOSE_SPACE".equals(type)){jdbc.update("UPDATE spaces SET status='ACTIVE',version=version+1,updated_at=? WHERE space_id=? AND status='CLOSED'",ts(clock.instant()),space);Map<String,Object>pre=read((String)row.get("pre_state_json"));Object members=pre.get("activeMembers");if(members instanceof List<?> list)for(Object item:list)if(item instanceof Map<?,?> m)jdbc.update("UPDATE space_members SET ended_at=NULL WHERE space_id=? AND user_id=?",space,String.valueOf(m.get("user_id")));return "空间及可恢复的原成员关系已恢复，失效邀请未恢复";}if("RESTRICT_REPORTING".equals(type)){jdbc.update("UPDATE accounts SET report_restricted_until=NULL WHERE account_id=?",row.get("appellant_id"));return "举报提交限制已解除";}return "无可恢复状态";}

    private Target target(String space,String type,String id){Map<String,Object>m;String affected=null;try{switch(type){case"SPACE"->{m=jdbc.queryForMap("SELECT space_id,name,description,status,creator_id,version FROM spaces WHERE space_id=?",id);if(!space.equals(id))throw forbidden("对象不属于该空间");affected=(String)m.get("creator_id");}case"MEMBER"->{m=jdbc.queryForMap("SELECT membership_id,space_id,user_id,role,joined_at,ended_at FROM space_members WHERE space_id=? AND user_id=?",space,id);affected=id;}case"TASK"->{m=jdbc.queryForMap("SELECT task_id,space_id,creator_id,title,requirement_text,due_at,overall_status,moderation_status,version FROM shared_tasks WHERE task_id=? AND space_id=?",id,space);affected=(String)m.get("creator_id");}case"COMMENT"->{m=jdbc.queryForMap("SELECT c.comment_id,t.space_id,c.author_id,c.content,c.created_at,c.moderation_status FROM task_comments c JOIN shared_tasks t ON t.task_id=c.task_id WHERE c.comment_id=? AND t.space_id=?",id,space);affected=(String)m.get("author_id");}default->throw bad("REPORT-TARGET","对象类型不合法");}}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new TaskException("REPORT-TARGET-404",HttpStatus.NOT_FOUND,"举报对象不存在或不属于该空间");}return new Target(m,affected);}
    private boolean isAdmin(String id){Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM accounts WHERE account_id=? AND platform_role='SYSTEM_ADMIN' AND status='ACTIVE'",Integer.class,id);return n!=null&&n>0;}
    private void requireAdmin(String id){if(!isAdmin(id))throw forbidden("仅系统管理员可执行此操作");}
    private Map<String,Object> requirePending(String id){try{return jdbc.queryForMap("SELECT * FROM governance_reports WHERE report_id=? AND report_status='PENDING'",id);}catch(Exception e){throw conflict("举报不存在或已被处理");}}
    private Map<String,Object> publicReport(Map<String,Object>r){Map<String,Object>m=new LinkedHashMap<>();for(String k:List.of("report_id","space_id","target_type","target_id","category","expected_action","priority","priority_reason","report_status","actual_action","review_reason","created_at","reviewed_at"))m.put(k,r.get(k));return m;}
    private void notifyUser(String user,String type,String target,String message){jdbc.update("INSERT INTO platform_notifications(notification_id,recipient_id,notification_type,target_id,message_text,created_at) VALUES(?,?,?,?,?,?)",id(),user,type,target,message,ts(clock.instant()));}
    private void audit(String operator,String operation,String targetType,String target,String reason,Object result){jdbc.update("INSERT INTO governance_audit_log(audit_id,operator_id,operation_type,target_type,target_id,reason_text,result_json,created_at) VALUES(?,?,?,?,?,?,?,?)",id(),operator,operation,targetType,target,reason,write(result),ts(clock.instant()));}
    private String write(Object value){try{return json.writeValueAsString(value);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}private Map<String,Object>read(String v){try{return json.readValue(v,new TypeReference<>(){});}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private static String upper(String v){return v==null?"":v.trim().toUpperCase();}private static String id(){return UUID.randomUUID().toString();}private static Timestamp ts(Instant v){return Timestamp.from(v);}private static TaskException bad(String c,String m){return new TaskException(c,HttpStatus.BAD_REQUEST,m);}private static TaskException forbidden(String m){return new TaskException("GOV-403",HttpStatus.FORBIDDEN,m);}private static TaskException conflict(String m){return new TaskException("GOV-409",HttpStatus.CONFLICT,m);}private record Target(Map<String,Object>snapshot,String affectedUserId){}
}
