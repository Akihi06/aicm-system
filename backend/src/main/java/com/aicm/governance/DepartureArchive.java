package com.aicm.governance;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

/** Capture only the labels visible to departing members, before ordinary data is deleted. */
public final class DepartureArchive {
    private DepartureArchive() {}

    public static void capture(JdbcTemplate jdbc, String space, String member, Instant at) {
        // Match MySQL's TIMESTAMP(3) rounding when the JDBC parameter has microseconds.
        Timestamp end = Timestamp.from(at);
        jdbc.update("""
                INSERT INTO departure_targets(space_id,user_id,ended_at,target_kind,target_id,label,affected_id)
                SELECT m.space_id,m.user_id,m.ended_at,'TASK',t.task_id,t.title,t.creator_id
                FROM space_members m JOIN shared_tasks t ON t.space_id=m.space_id
                WHERE m.space_id=? AND m.ended_at=CAST(? AS DATETIME(3)) AND (? IS NULL OR m.user_id=?)
                  AND t.moderation_status='VISIBLE' AND t.updated_at<=m.ended_at
                  AND (EXISTS (SELECT 1 FROM task_executors e WHERE e.task_id=t.task_id AND e.user_id=m.user_id)
                    OR EXISTS (SELECT 1 FROM task_executor_history h WHERE h.task_id=t.task_id AND h.user_id=m.user_id
                        AND h.archived_at>=m.joined_at)
                    OR EXISTS (SELECT 1 FROM task_comments c WHERE c.task_id=t.task_id AND c.author_id=m.user_id
                        AND c.created_at BETWEEN m.joined_at AND m.ended_at))
                UNION ALL
                SELECT m.space_id,m.user_id,m.ended_at,'COMMENT',c.comment_id,CONCAT(a.username,' · ',LEFT(c.content,48)),c.author_id
                FROM space_members m JOIN shared_tasks t ON t.space_id=m.space_id
                JOIN task_executors e ON t.task_id=e.task_id AND e.user_id=m.user_id
                JOIN task_comments c ON c.task_id=t.task_id JOIN accounts a ON a.account_id=c.author_id
                WHERE m.space_id=? AND m.ended_at=CAST(? AS DATETIME(3)) AND (? IS NULL OR m.user_id=?)
                  AND c.created_at BETWEEN m.joined_at AND m.ended_at
                  AND c.moderation_status='VISIBLE' AND t.moderation_status='VISIBLE'
                """, space,end,member,member,space,end,member,member);
    }
}
