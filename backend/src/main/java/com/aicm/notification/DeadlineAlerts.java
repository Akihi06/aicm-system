package com.aicm.notification;

import com.aicm.account.application.EmailRecoveryService;
import com.aicm.task.application.TaskException;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@EnableScheduling
public class DeadlineAlerts {
    private final JdbcTemplate db;
    private final EmailRecoveryService email;
    public DeadlineAlerts(JdbcTemplate db,EmailRecoveryService email){this.db=db;this.email=email;}
    public record Settings(int hours,boolean email,boolean verified,boolean mailAvailable,boolean details){}
    public Settings settings(String user){
        return db.queryForObject("""
            SELECT reminder_hours,reminder_email,recovery_email IS NOT NULL,COALESCE(reminder_details,NOT reminder_email) FROM accounts WHERE account_id=?
            """,(rs,n)->new Settings(rs.getInt(1),rs.getBoolean(2),rs.getBoolean(3),email.canRemind(),rs.getBoolean(4)),user);
    }
    public Settings save(String user,int hours,boolean mail,Boolean details){
        if(!Set.of(0,1,3,6,12,24,48).contains(hours) ||
                (mail && (!email.canRemind() || hours==0 || !settings(user).verified())))
            throw new TaskException("REMINDER",HttpStatus.BAD_REQUEST,"请检查提醒时间或绑定邮箱");
        // Never turn on title sharing through a legacy client that omitted this choice.
        db.update("UPDATE accounts SET reminder_hours=?,reminder_email=?,reminder_details=COALESCE(?,reminder_details) WHERE account_id=?",
                hours,mail,mail?details:null,user);
        return settings(user);
    }
    // Recheck authorization and the current deadline on every read, including unread counts.
    public static final String VISIBLE = """
        FROM deadline_alerts d JOIN accounts u ON d.recipient_id=u.account_id
        LEFT JOIN private_tasks p ON d.origin='PRIVATE' AND p.task_id=d.task_id AND p.owner_id=d.recipient_id
        LEFT JOIN shared_tasks t ON d.origin='TASK' AND t.task_id=d.task_id AND t.moderation_status='VISIBLE'
        LEFT JOIN spaces s ON t.space_id=s.space_id AND s.status='ACTIVE' AND s.archived_at IS NULL
        LEFT JOIN space_members m ON m.space_id=s.space_id AND m.user_id=d.recipient_id AND m.ended_at IS NULL
        LEFT JOIN task_executors e ON e.task_id=t.task_id AND e.user_id=d.recipient_id AND e.suspended=FALSE
        WHERE d.recipient_id=? AND u.reminder_hours>0 AND d.overdue=(d.due_at<CURRENT_TIMESTAMP(3))
        AND d.due_at<=TIMESTAMPADD(HOUR,u.reminder_hours,CURRENT_TIMESTAMP(3))
        AND ((p.due_at=d.due_at AND p.task_status<>'COMPLETED') OR
             (m.user_id IS NOT NULL AND t.due_at=d.due_at AND t.overall_status<>'COMPLETED'
               AND (e.execution_status<>'COMPLETED' OR (d.overdue AND m.role='SPACE_ADMIN'))))
        """;
    private static final String DUE = """
        SELECT a.account_id,a.recovery_email,a.reminder_email,v.task_id,v.origin,v.due_at,
               v.due_at<CURRENT_TIMESTAMP(3) AS overdue
        FROM (
          SELECT owner_id user_id,task_id,'PRIVATE' origin,due_at FROM private_tasks
            WHERE task_status<>'COMPLETED' AND due_at IS NOT NULL
          UNION
          SELECT m.user_id,t.task_id,'TASK',t.due_at FROM shared_tasks t
            JOIN spaces s ON s.space_id=t.space_id AND s.status='ACTIVE' AND s.archived_at IS NULL
            JOIN space_members m ON m.space_id=s.space_id AND m.ended_at IS NULL
            LEFT JOIN task_executors e ON e.task_id=t.task_id AND e.user_id=m.user_id AND e.suspended=FALSE
            WHERE t.moderation_status='VISIBLE' AND t.overall_status<>'COMPLETED'
              AND (e.execution_status<>'COMPLETED' OR (m.role='SPACE_ADMIN' AND t.due_at<CURRENT_TIMESTAMP(3)))
        ) v JOIN accounts a ON a.account_id=v.user_id AND a.status='ACTIVE'
        WHERE a.reminder_hours>0 AND v.due_at>=CURRENT_TIMESTAMP(3)-INTERVAL 1 DAY
        AND v.due_at<=TIMESTAMPADD(HOUR,a.reminder_hours,CURRENT_TIMESTAMP(3))
        AND NOT EXISTS (SELECT 1 FROM deadline_alerts d WHERE d.task_id=v.task_id AND d.recipient_id=v.user_id
             AND d.due_at=v.due_at AND d.overdue=(v.due_at<CURRENT_TIMESTAMP(3)))
        ORDER BY v.due_at LIMIT 300
        """;
    @Scheduled(initialDelayString="${aicm.alerts.initial:15000}",fixedDelayString="${aicm.alerts.interval:60000}")
    public void scan(){
        var recipients=new HashMap<String,String>();
        var batch=new HashMap<String,List<String>>();
        db.query(DUE,rs->{
            String id=UUID.randomUUID().toString();
            String user=rs.getString(1);
            int added=db.update("""
                INSERT IGNORE INTO deadline_alerts(notification_id,recipient_id,task_id,origin,due_at,overdue,created_at)
                VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP(3))
                """,id,user,rs.getString(4),rs.getString(5),rs.getTimestamp(6),rs.getBoolean(7));
            if(added==1 && rs.getBoolean(3) && rs.getString(2)!=null) {
                recipients.put(user,rs.getString(2));
                batch.computeIfAbsent(user,k->new ArrayList<>()).add(id);
            }
        });
        recipients.forEach((user,address)->{
            try {
                var args=new ArrayList<Object>(List.of(user,address));
                args.addAll(batch.get(user));
                String placeholders=String.join(",",Collections.nCopies(batch.get(user).size(),"?"));
                var rows=db.query("""
                    SELECT CASE WHEN u.reminder_details=1 THEN COALESCE(p.title,t.title) END AS label,d.due_at,COALESCE(p.due_date,t.due_date) AS due_date
                    """ + VISIBLE + """
                    AND u.status='ACTIVE' AND u.reminder_email=1 AND u.recovery_email=?
                    AND d.notification_id IN (""" + placeholders + ") ORDER BY d.due_at,d.notification_id",
                    (r,index)->new ReminderDigest.Entry(r.getString("label"),r.getTimestamp("due_at").toInstant(),r.getObject("due_date",java.time.LocalDate.class)),args.toArray());
                if(!rows.isEmpty()) email.sendReminder(address,ReminderDigest.build(rows,Instant.now()));
            }catch(org.springframework.mail.MailException ignored){
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Deadline mail unavailable. In-app reminders retained.");
            }
        });
        db.update("DELETE FROM deadline_alerts WHERE due_at<CURRENT_TIMESTAMP(3)-INTERVAL 30 DAY");
    }
}
