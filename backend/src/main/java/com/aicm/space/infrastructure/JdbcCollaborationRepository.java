package com.aicm.space.infrastructure;

import com.aicm.notification.domain.Notification;
import com.aicm.space.application.CollaborationRepository;
import com.aicm.space.domain.*;
import com.aicm.task.domain.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCollaborationRepository implements CollaborationRepository {
    private final JdbcTemplate jdbc;

    public JdbcCollaborationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public void insertSpace(Space s) {
        jdbc.update("INSERT INTO spaces(space_id,creator_id,name,description,status,version,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?)",
                s.id(), s.creatorId(), s.name(), s.description(), s.status().name(), s.version(), ts(s.createdAt()), ts(s.updatedAt()));
    }
    private static final String SPACE_SQL = """
            SELECT s.*, FALSE AS is_deputy, manager.user_id AS admin_id, maker.username AS creator_name
            FROM spaces s JOIN accounts maker ON maker.account_id=s.creator_id
            LEFT JOIN space_members manager ON manager.space_id=s.space_id
                AND manager.role='SPACE_ADMIN' AND manager.ended_at IS NULL
            """;

    private String writeLock() {
        return org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                ? "" : " FOR UPDATE";
    }
    @Override public Optional<Space> findSpace(String id) {
        return one(SPACE_SQL + " WHERE s.space_id=?" + writeLock(), this::space, id);
    }
    @Override public void cancelPendingTakeover(String spaceId) {
        jdbc.update("UPDATE space_takeovers SET state='CANCELLED',decided_at=CURRENT_TIMESTAMP(3) WHERE space_id=? AND state='PENDING'",spaceId);
    }
    @Override public boolean setTransfer(String id,long version,String target) {
        return jdbc.update("""
                UPDATE spaces SET transfer_target=?,version=version+1,updated_at=CURRENT_TIMESTAMP(3)
                WHERE space_id=? AND version=? AND status='ACTIVE'
                """,target,id,version)==1;
    }
    @Override public boolean setArchive(String id,long version,Instant at) {
        return jdbc.update("""
                UPDATE spaces SET archived_at=?,version=version+1,updated_at=CURRENT_TIMESTAMP(3)
                WHERE space_id=? AND version=? AND status='ACTIVE' AND transfer_target IS NULL
                """,ts(at),id,version)==1;
    }
    @Override public boolean changeRole(String spaceId,String userId,SpaceRole expected,SpaceRole next) {
        return jdbc.update("""
                UPDATE space_members SET deputy=FALSE,role=? WHERE space_id=? AND user_id=? AND role=? AND ended_at IS NULL
                """,next.name(),spaceId,userId,expected.name())==1;
    }
    @Override public Impact impact(String spaceId) {
        return jdbc.queryForObject("""
                SELECT s.name,
                  (SELECT COUNT(*) FROM space_members m WHERE m.space_id=s.space_id AND m.ended_at IS NULL),
                  (SELECT COUNT(*) FROM shared_tasks t WHERE t.space_id=s.space_id),
                  (SELECT COUNT(*) FROM shared_tasks t WHERE t.space_id=s.space_id AND t.overall_status<>'COMPLETED')
                FROM spaces s WHERE s.space_id=?
                """,(rs,n)->new Impact(rs.getString(1),rs.getInt(2),rs.getInt(3),rs.getInt(4)), spaceId);
    }
    @Override public List<Space> findSpacesForUser(String userId) {
        return jdbc.query(SPACE_SQL.replace("FALSE AS is_deputy","m.deputy AS is_deputy") + " JOIN space_members m ON m.space_id=s.space_id WHERE m.user_id=? AND m.ended_at IS NULL AND s.status='ACTIVE' ORDER BY s.archived_at IS NOT NULL,s.updated_at DESC", this::space, userId);
    }
    @Override public boolean updateSpace(String id,long version,String name,String description,Instant updatedAt) {
        return jdbc.update("UPDATE spaces SET name=?,description=?,version=version+1,updated_at=? WHERE space_id=? AND version=? AND status='ACTIVE'",
                name,description,ts(updatedAt),id,version)==1;
    }
    @Override public boolean dissolveSpace(String id,long version,Instant at) {
        return jdbc.update("UPDATE spaces SET status='DISSOLVED',dissolved_at=?,version=version+1,updated_at=? WHERE space_id=? AND version=? AND status='ACTIVE'",
                ts(at),ts(at),id,version)==1;
    }
    @Override public void deleteNotificationsForSpace(String spaceId) {
        jdbc.update("DELETE FROM change_notifications WHERE (target_type='SPACE' AND target_id=?) OR (target_type='TASK' AND target_id IN (SELECT task_id FROM shared_tasks WHERE space_id=?)) OR (target_type='INVITATION' AND target_id IN (SELECT invitation_id FROM space_invitations WHERE space_id=?))",spaceId,spaceId,spaceId);
    }
    @Override public void deleteTasksForSpace(String spaceId) {
        jdbc.update("DELETE FROM task_stars WHERE task_id IN (SELECT task_id FROM shared_tasks WHERE space_id=?)",spaceId);
        jdbc.update("DELETE FROM shared_tasks WHERE space_id=?",spaceId);
    }

    @Override public void insertMember(SpaceMember m) {
        jdbc.update("INSERT INTO space_members(membership_id,space_id,user_id,role,joined_at,ended_at) VALUES(?,?,?,?,?,?)",
                m.id(),m.spaceId(),m.userId(),m.role().name(),ts(m.joinedAt()),ts(m.endedAt()));
    }
    @Override public boolean setDeputy(String space,String member,boolean deputy) {
        return jdbc.update("UPDATE space_members SET deputy=? WHERE space_id=? AND user_id=? AND role='MEMBER' AND ended_at IS NULL AND deputy<>?",
                deputy,space,member,deputy)==1;
    }
    @Override public void resumeExecutor(String task,String user) {
        jdbc.update("UPDATE task_executors SET suspended=FALSE,version=version+1 WHERE task_id=? AND user_id=? AND suspended=TRUE",task,user);
    }
    @Override public boolean unchangedContent(String task,long expected) {
        return jdbc.queryForObject("SELECT COALESCE(last_edit_version,version)<=? AND version>=? FROM shared_tasks WHERE task_id=? FOR UPDATE",
                Boolean.class,expected,expected,task);
    }
    @Override public void activateMember(SpaceMember m) {
        // A renewed membership restores access, never an outstanding responsibility.
        jdbc.update("""
            UPDATE task_executors SET suspended=TRUE,version=version+1
            WHERE user_id=? AND execution_status<>'COMPLETED'
              AND task_id IN (SELECT task_id FROM shared_tasks WHERE space_id=?)
            """,m.userId(),m.spaceId());
        jdbc.update("INSERT INTO space_members(membership_id,space_id,user_id,role,joined_at,ended_at) VALUES(?,?,?,?,?,NULL) ON DUPLICATE KEY UPDATE membership_id=VALUES(membership_id),role='MEMBER',deputy=FALSE,joined_at=VALUES(joined_at),ended_at=NULL",
                m.id(),m.spaceId(),m.userId(),m.role().name(),ts(m.joinedAt()));
    }
    @Override public Optional<SpaceMember> findActiveMember(String spaceId,String userId) {
        return one("SELECT m.*,a.username FROM space_members m JOIN accounts a ON a.account_id=m.user_id WHERE m.space_id=? AND m.user_id=? AND m.ended_at IS NULL"+writeLock(),this::member,spaceId,userId);
    }
    @Override public List<SpaceMember> findActiveMembers(String spaceId) {
        return jdbc.query("SELECT m.*,a.username FROM space_members m JOIN accounts a ON a.account_id=m.user_id WHERE m.space_id=? AND m.ended_at IS NULL ORDER BY m.joined_at",this::member,spaceId);
    }
    @Override public boolean endMember(String spaceId,String userId,Instant at) {
        boolean ended = jdbc.update("UPDATE space_members SET deputy=FALSE,ended_at=? WHERE space_id=? AND user_id=? AND ended_at IS NULL AND role='MEMBER'",ts(at),spaceId,userId)==1;
        if (ended) {
            jdbc.update("UPDATE space_takeovers SET state='CANCELLED',decided_at=? WHERE space_id=? AND applicant=? AND state='PENDING'",ts(at),spaceId,userId);
            jdbc.update("UPDATE spaces SET transfer_target=NULL,version=version+1 WHERE space_id=? AND transfer_target=?",spaceId,userId);
            com.aicm.governance.DepartureArchive.capture(jdbc,spaceId,userId,at);
        }
        return ended;
    }
    @Override public void endAllMembers(String spaceId,Instant at) { jdbc.update("UPDATE space_members SET ended_at=? WHERE space_id=? AND ended_at IS NULL",ts(at),spaceId);
        com.aicm.governance.DepartureArchive.capture(jdbc,spaceId,null,at);
    }
    @Override public void insertSpaceChange(SpaceChangeRecord c) { jdbc.update("INSERT INTO space_change_records(change_id,space_id,operator_id,change_type,before_json,after_json,created_at) VALUES(?,?,?,?,?,?,?)",c.id(),c.spaceId(),c.operatorId(),c.changeType(),c.beforeJson(),c.afterJson(),ts(c.createdAt())); }
    @Override public List<SpaceChangeRecord> findSpaceChanges(String spaceId) { return jdbc.query("SELECT c.*,a.username operator_username FROM space_change_records c JOIN accounts a ON a.account_id=c.operator_id WHERE c.space_id=? ORDER BY c.created_at,c.change_id",this::spaceChange,spaceId); }

    @Override public Optional<String> findAccountId(String username) { return scalar("SELECT account_id FROM accounts WHERE username=? AND status='ACTIVE'",username); }
    @Override public Optional<String> findUsername(String userId) { return scalar("SELECT username FROM accounts WHERE account_id=?",userId); }
    @Override public boolean isSystemAdmin(String userId) { Long count=jdbc.queryForObject("SELECT COUNT(*) FROM accounts WHERE account_id=? AND platform_role='SYSTEM_ADMIN'",Long.class,userId);return count!=null&&count>0; }
    @Override public void insertInvitation(SpaceInvitation i) {
        jdbc.update("INSERT INTO space_invitations(invitation_id,space_id,inviter_id,invitee_id,message,status,responded_at,created_at) VALUES(?,?,?,?,?,?,?,?)",
                i.id(),i.spaceId(),i.inviterId(),i.inviteeId(),i.message(),i.status().name(),ts(i.respondedAt()),ts(i.createdAt()));
    }
    @Override public Optional<SpaceInvitation> findInvitation(String id) {
        return one("SELECT i.*,s.name space_name,a.username invitee_username FROM space_invitations i JOIN spaces s ON s.space_id=i.space_id JOIN accounts a ON a.account_id=i.invitee_id WHERE i.invitation_id=?",this::invitation,id);
    }
    @Override public Optional<SpaceInvitation> findPendingInvitation(String spaceId,String inviteeId) {
        return one("SELECT i.*,s.name space_name,a.username invitee_username FROM space_invitations i JOIN spaces s ON s.space_id=i.space_id JOIN accounts a ON a.account_id=i.invitee_id WHERE i.space_id=? AND i.invitee_id=? AND i.status='PENDING'",this::invitation,spaceId,inviteeId);
    }
    @Override public boolean hasActivePlatformRestriction(String spaceId,String userId) {
        Long count=jdbc.queryForObject("SELECT COUNT(*) FROM member_platform_restrictions WHERE space_id=? AND user_id=? AND active=TRUE",Long.class,spaceId,userId);
        return count!=null&&count>0;
    }
    @Override public List<SpaceInvitation> findPendingInvitationsForUser(String userId) {
        return jdbc.query("SELECT i.*,s.name space_name,a.username invitee_username FROM space_invitations i JOIN spaces s ON s.space_id=i.space_id JOIN accounts a ON a.account_id=i.invitee_id WHERE i.invitee_id=? AND i.status='PENDING' AND s.status='ACTIVE' ORDER BY i.created_at DESC",this::invitation,userId);
    }
    @Override public List<SpaceInvitation> findInvitationsForSpace(String spaceId) {
        return jdbc.query("""
                SELECT i.*,s.name space_name,a.username invitee_username FROM space_invitations i
                JOIN spaces s ON s.space_id=i.space_id JOIN accounts a ON a.account_id=i.invitee_id
                WHERE i.space_id=? ORDER BY i.created_at DESC
                """,this::invitation,spaceId);
    }
    @Override public boolean respondInvitation(String id,String inviteeId,String status,Instant at) {
        return jdbc.update("UPDATE space_invitations SET status=?,responded_at=? WHERE invitation_id=? AND invitee_id=? AND status='PENDING'",status,ts(at),id,inviteeId)==1;
    }
    @Override public void cancelPendingInvitations(String spaceId,Instant at) { jdbc.update("UPDATE space_invitations SET status='CANCELLED',responded_at=? WHERE space_id=? AND status='PENDING'",ts(at),spaceId); }

    @Override public void insertTask(SharedTask t) {
        jdbc.update("INSERT INTO shared_tasks(task_id,creator_id,space_id,title,requirement_text,due_at,execution_mode,overall_status,version,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                t.id(),t.creatorId(),t.spaceId(),t.title(),t.requirement(),ts(t.dueAt()),t.executionMode().name(),t.overallStatus().name(),t.version(),ts(t.createdAt()),ts(t.updatedAt()));
    }
    @Override public Optional<SharedTask> findTask(String id) { return one("SELECT * FROM shared_tasks WHERE task_id=? AND moderation_status='VISIBLE'",this::task,id); }
    @Override public List<SharedTask> findTasksForSpace(String spaceId) { return jdbc.query("SELECT * FROM shared_tasks WHERE space_id=? AND moderation_status='VISIBLE' ORDER BY due_at IS NULL,due_at,created_at",this::task,spaceId); }
    @Override public boolean updateTask(String id,long version,String title,String requirement,Instant dueAt,ExecutionStatus status,Instant at) {
        return jdbc.update("UPDATE shared_tasks SET title=?,requirement_text=?,due_date=IF(due_at <=> ?,due_date,NULL),due_at=?,overall_status=?,last_edit_version=version+1,version=version+1,updated_at=? WHERE task_id=? AND version=?",
                title,requirement,ts(dueAt),ts(dueAt),status.name(),ts(at),id,version)==1;
    }
    @Override public boolean updateTaskAssignment(String id,long version,ExecutionMode mode,ExecutionStatus status,Instant at) {
        return jdbc.update("""
                UPDATE shared_tasks SET execution_mode=?,overall_status=?,last_edit_version=version+1,version=version+1,updated_at=?
                WHERE task_id=? AND version=?
                """,mode.name(),status.name(),ts(at),id,version)==1;
    }
    @Override public boolean updateTaskStatus(String id,long version,ExecutionStatus status,Instant at) {
        return jdbc.update("UPDATE shared_tasks SET overall_status=?,last_edit_version=COALESCE(last_edit_version,version),version=version+1,updated_at=? WHERE task_id=? AND version=?",status.name(),ts(at),id,version)==1;
    }
    @Override public boolean deleteTask(String id,long version) {
        if(jdbc.update("DELETE FROM shared_tasks WHERE task_id=? AND version=?",id,version)!=1) return false;
        jdbc.update("DELETE FROM task_stars WHERE task_id=?",id);
        return true;
    }

    @Override public void setWorkload(String taskId,String userId,int workload) {
        jdbc.update("UPDATE task_executors SET workload=? WHERE task_id=? AND user_id=?",workload,taskId,userId);
    }
    @Override public void insertExecutor(TaskExecutor e) { jdbc.update("INSERT INTO task_executors(task_id,user_id,execution_status,started_at,completed_at,version) VALUES(?,?,?,?,?,?)",e.taskId(),e.userId(),e.status().name(),ts(e.startedAt()),ts(e.completedAt()),e.version()); }
    @Override public List<TaskExecutor> spaceExecutors(String spaceId) {
        return jdbc.query("""
            SELECT e.*,a.username FROM task_executors e JOIN accounts a ON a.account_id=e.user_id
            JOIN shared_tasks t ON t.task_id=e.task_id WHERE t.space_id=? AND t.moderation_status='VISIBLE'
            ORDER BY a.username
            """,this::executor,spaceId);
    }
    @Override public List<TaskExecutor> findExecutors(String taskId) { return jdbc.query("SELECT e.*,a.username FROM task_executors e JOIN accounts a ON a.account_id=e.user_id WHERE e.task_id=? ORDER BY a.username",this::executor,taskId); }
    @Override public Optional<TaskExecutor> findExecutor(String taskId,String userId) { return one("SELECT e.*,a.username FROM task_executors e JOIN accounts a ON a.account_id=e.user_id WHERE e.task_id=? AND e.user_id=?",this::executor,taskId,userId); }
    @Override public void archiveAndDeleteExecutor(String taskId,String userId,String archivedBy,Instant archivedAt) {
        jdbc.update("INSERT INTO task_executor_history(history_id,task_id,user_id,execution_status,started_at,completed_at,archived_at,archived_by,progress_percent) SELECT UUID(),task_id,user_id,execution_status,started_at,completed_at,?,?,CASE execution_status WHEN 'COMPLETED' THEN 100 WHEN 'NOT_STARTED' THEN 0 ELSE progress_percent END FROM task_executors WHERE task_id=? AND user_id=?",ts(archivedAt),archivedBy,taskId,userId);
        jdbc.update("UPDATE task_steps SET assignee=NULL,version=version+1 WHERE shared_id=? AND assignee=?",taskId,userId);
        jdbc.update("DELETE FROM task_executors WHERE task_id=? AND user_id=?",taskId,userId);
    }
    @Override public boolean updateExecutorStatus(String taskId,String userId,long version,ExecutionStatus status,Instant started,Instant completed,Integer progress,Integer resume) {
        return jdbc.update("UPDATE task_executors SET progress_percent=?,resume_percent=?,execution_status=?,started_at=?,completed_at=?,version=version+1 WHERE task_id=? AND user_id=? AND version=?",progress,resume,status.name(),ts(started),ts(completed),taskId,userId,version)==1;
    }

    @Override public void insertComment(TaskComment c) { jdbc.update("INSERT INTO task_comments(comment_id,task_id,author_id,content,created_at,reply_to) VALUES(?,?,?,?,?,?)",c.id(),c.taskId(),c.authorId(),c.content(),ts(c.createdAt()),c.replyTo()); }
    @Override public List<TaskComment> findComments(String taskId) { return jdbc.query("SELECT c.*,a.username author_username FROM task_comments c JOIN accounts a ON a.account_id=c.author_id WHERE c.task_id=? AND c.moderation_status='VISIBLE' ORDER BY c.created_at,c.comment_id",this::comment,taskId); }
    @Override public void insertChange(TaskChangeRecord c) { jdbc.update("INSERT INTO task_change_records(change_id,task_id,operator_id,change_type,before_json,after_json,created_at) VALUES(?,?,?,?,?,?,?)",c.id(),c.taskId(),c.operatorId(),c.changeType(),c.beforeJson(),c.afterJson(),ts(c.createdAt())); }
    @Override public List<TaskChangeRecord> findChanges(String taskId) { return jdbc.query("SELECT c.*,a.username operator_username FROM task_change_records c JOIN accounts a ON a.account_id=c.operator_id WHERE c.task_id=? ORDER BY c.created_at,c.change_id",this::change,taskId); }

    @Override public void insertNotification(Notification n) {
        // Collapse only unread, ordinary comments on the same task. Direct replies and mentions stay separate.
        if ("TASK".equals(n.targetType()) && n.payloadJson().contains("\"type\":\"COMMENT\"")
                && jdbc.update("""
                    UPDATE change_notifications SET payload_json=?,created_at=? WHERE recipient_id=? AND target_id=?
                      AND target_type='TASK' AND notification_state='UNREAD' AND created_at>=?
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload_json,'$.type'))='COMMENT'
                    """,n.payloadJson(),ts(n.createdAt()),n.recipientId(),n.targetId(),ts(n.createdAt().minusSeconds(120)))>0) return;
        jdbc.update("INSERT INTO change_notifications(notification_id,recipient_id,event_id,notification_state,read_at,target_type,target_id,payload_json,created_at) VALUES(?,?,?,?,?,?,?,?,?)",n.id(),n.recipientId(),n.eventId(),n.state(),ts(n.readAt()),n.targetType(),n.targetId(),n.payloadJson(),ts(n.createdAt())); }
    // Apply authorization before pagination and counting, including when a member has left a space.
    private static final String VISIBLE = """
            FROM change_notifications n
            LEFT JOIN shared_tasks t ON n.target_type='TASK' AND t.task_id=n.target_id AND t.moderation_status='VISIBLE'
            LEFT JOIN space_members m ON m.space_id=IF(n.target_type='TASK',t.space_id,n.target_id)
                AND m.user_id=n.recipient_id AND m.ended_at IS NULL
            WHERE n.recipient_id=? AND (n.target_type NOT IN ('SPACE','TASK') OR m.user_id IS NOT NULL)
            """;
    private static final String INBOX = """
            SELECT n.notification_id,n.recipient_id,n.event_id,n.notification_state,n.read_at,n.target_type,
                   n.target_id,CAST(n.payload_json AS CHAR CHARACTER SET utf8mb4) AS payload_json,n.created_at
            """ + VISIBLE + """
            UNION ALL
            SELECT notification_id,recipient_id,notification_id,IF(read_at IS NULL,'UNREAD','READ'),read_at,
                   'PLATFORM',target_id,CAST(JSON_OBJECT('type',notification_type,'message',message_text) AS CHAR CHARACTER SET utf8mb4),created_at
            FROM platform_notifications WHERE recipient_id=?
            UNION ALL
            SELECT d.notification_id,d.recipient_id,d.notification_id,IF(d.read_at IS NULL,'UNREAD','READ'),d.read_at,
                   d.origin,d.task_id,CAST(JSON_OBJECT('type',IF(d.overdue,'OVERDUE','DUE_SOON'),
                   'title',COALESCE(p.title,t.title)) AS CHAR CHARACTER SET utf8mb4),d.created_at
            """ + com.aicm.notification.DeadlineAlerts.VISIBLE;
    private static final String FILTERED = " FROM (" + INBOX + ") inbox WHERE (?=0 OR notification_state='UNREAD') AND (?='' OR target_type=?)";

    @Override
    public List<Notification> findNotifications(String user, boolean unread, String type, int limit, long offset) {
        return jdbc.query("SELECT *" + FILTERED + " ORDER BY created_at DESC,notification_id DESC LIMIT ? OFFSET ?",
                this::notification, user, user, user, unread, type, type, limit, offset);
    }
    @Override
    public Optional<Notification> findNotification(String user, String id) {
        return one("SELECT * FROM (" + INBOX + ") inbox WHERE notification_id=?", this::notification, user, user, user, id);
    }
    @Override
    public long countNotifications(String user, boolean unread, String type) {
        return jdbc.queryForObject("SELECT COUNT(*)" + FILTERED, Long.class, user, user, user, unread, type, type);
    }
    @Override
    public long countUnreadNotifications(String user) {
        return jdbc.queryForObject("SELECT (SELECT COUNT(*) " + VISIBLE + " AND n.notification_state='UNREAD')"
                + " + (SELECT COUNT(*) FROM platform_notifications WHERE recipient_id=? AND read_at IS NULL)"
                + " + (SELECT COUNT(*) " + com.aicm.notification.DeadlineAlerts.VISIBLE + " AND d.read_at IS NULL)",
                Long.class, user, user,user);
    }
    @Override
    public boolean markNotificationRead(String id,String recipientId,Instant at) {
        return jdbc.update("UPDATE change_notifications SET notification_state='READ',read_at=COALESCE(read_at,?) WHERE notification_id=? AND recipient_id=?",ts(at),id,recipientId)==1
                || jdbc.update("UPDATE deadline_alerts SET read_at=COALESCE(read_at,?) WHERE notification_id=? AND recipient_id=?",ts(at),id,recipientId)==1
                || jdbc.update("UPDATE platform_notifications SET read_at=COALESCE(read_at,?) WHERE notification_id=? AND recipient_id=?",ts(at),id,recipientId)==1;
    }

    @Override public void markAllRead(String recipientId,Instant at) {
        jdbc.update("UPDATE change_notifications SET notification_state='READ',read_at=? WHERE recipient_id=? AND read_at IS NULL",ts(at),recipientId);
        jdbc.update("UPDATE deadline_alerts SET read_at=? WHERE recipient_id=? AND read_at IS NULL",ts(at),recipientId);
        jdbc.update("UPDATE platform_notifications SET read_at=? WHERE recipient_id=? AND read_at IS NULL",ts(at),recipientId);
    }
    @Override public Optional<String> findIdempotentResult(String userId,String operation,String key) { return scalar("SELECT result_id FROM idempotency_records WHERE user_id=? AND operation_name=? AND idempotency_key=?",userId,operation,key); }
    @Override public void insertIdempotentResult(String userId,String operation,String key,String resultId,Instant at) { jdbc.update("INSERT INTO idempotency_records(user_id,operation_name,idempotency_key,result_id,created_at) VALUES(?,?,?,?,?)",userId,operation,key,resultId,ts(at)); }

    private Space space(ResultSet r,int n)throws SQLException { return new Space(r.getString("space_id"),r.getString("creator_id"),r.getString("name"),r.getString("description"),SpaceStatus.valueOf(r.getString("status")),r.getLong("version"),instant(r,"created_at"),instant(r,"updated_at"),r.getString("admin_id"),r.getString("creator_name"),instant(r,"archived_at"),r.getString("transfer_target"),r.getBoolean("is_deputy")); }
    private SpaceMember member(ResultSet r,int n)throws SQLException { return new SpaceMember(r.getString("membership_id"),r.getString("space_id"),r.getString("user_id"),r.getString("username"),SpaceRole.valueOf(r.getString("role")),instant(r,"joined_at"),instant(r,"ended_at"),r.getBoolean("deputy")); }
    private SpaceChangeRecord spaceChange(ResultSet r,int n)throws SQLException { return new SpaceChangeRecord(r.getString("change_id"),r.getString("space_id"),r.getString("operator_id"),r.getString("operator_username"),r.getString("change_type"),r.getString("before_json"),r.getString("after_json"),instant(r,"created_at")); }
    private SpaceInvitation invitation(ResultSet r,int n)throws SQLException { return new SpaceInvitation(r.getString("invitation_id"),r.getString("space_id"),r.getString("space_name"),r.getString("inviter_id"),r.getString("invitee_id"),r.getString("invitee_username"),r.getString("message"),InvitationStatus.valueOf(r.getString("status")),instant(r,"responded_at"),instant(r,"created_at")); }
    private SharedTask task(ResultSet r,int n)throws SQLException { return new SharedTask(r.getString("task_id"),r.getString("creator_id"),r.getString("space_id"),r.getString("title"),r.getString("requirement_text"),instant(r,"due_at"),ExecutionMode.valueOf(r.getString("execution_mode")),ExecutionStatus.valueOf(r.getString("overall_status")),r.getLong("version"),instant(r,"created_at"),instant(r,"updated_at"),r.getObject("last_edit_version")==null ? r.getLong("version") : r.getLong("last_edit_version"),r.getObject("due_date",java.time.LocalDate.class)); }
    private TaskExecutor executor(ResultSet r,int n)throws SQLException { return new TaskExecutor(r.getString("task_id"),r.getString("user_id"),r.getString("username"),ExecutionStatus.valueOf(r.getString("execution_status")),instant(r,"started_at"),instant(r,"completed_at"),r.getLong("version"),r.getObject("progress_percent",Integer.class),r.getObject("resume_percent",Integer.class),r.getBoolean("suspended"),r.getInt("workload"),r.getString("progress_mode")); }
    private TaskComment comment(ResultSet r,int n)throws SQLException { return new TaskComment(r.getString("comment_id"),r.getString("task_id"),r.getString("author_id"),r.getString("author_username"),r.getString("content"),instant(r,"created_at"),r.getString("reply_to")); }
    private TaskChangeRecord change(ResultSet r,int n)throws SQLException { return new TaskChangeRecord(r.getString("change_id"),r.getString("task_id"),r.getString("operator_id"),r.getString("operator_username"),r.getString("change_type"),r.getString("before_json"),r.getString("after_json"),instant(r,"created_at")); }
    private Notification notification(ResultSet r,int n)throws SQLException { return new Notification(r.getString("notification_id"),r.getString("recipient_id"),r.getString("event_id"),r.getString("notification_state"),instant(r,"read_at"),r.getString("target_type"),r.getString("target_id"),r.getString("payload_json"),instant(r,"created_at")); }
    private <T> Optional<T> one(String sql,org.springframework.jdbc.core.RowMapper<T> mapper,Object...args){try{return Optional.ofNullable(jdbc.queryForObject(sql,mapper,args));}catch(EmptyResultDataAccessException e){return Optional.empty();}}
    private Optional<String> scalar(String sql,Object...args){try{return Optional.ofNullable(jdbc.queryForObject(sql,String.class,args));}catch(EmptyResultDataAccessException e){return Optional.empty();}}
    private static Timestamp ts(Instant value){return value==null?null:Timestamp.from(value);}
    private static Instant instant(ResultSet r,String column)throws SQLException{Timestamp value=r.getTimestamp(column);return value==null?null:value.toInstant();}
}
