package com.aicm.task.infrastructure;

import com.aicm.task.application.PrivateTaskRepository;
import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.PrivateTask;
import com.aicm.task.domain.TaskSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPrivateTaskRepository implements PrivateTaskRepository {
    private final JdbcTemplate jdbc;

    public JdbcPrivateTaskRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(PrivateTask task) {
        jdbc.update("""
                INSERT INTO private_tasks(task_id,owner_id,title,requirement_text,due_at,progress_percent,task_status,source_type,version,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, task.id(), task.ownerId(), task.title(), task.requirement(), timestamp(task.dueAt()),
                task.progressPercent(), task.status().name(), task.source().name(), task.version(),
                timestamp(task.createdAt()), timestamp(task.updatedAt()));
    }

    @Override
    public Optional<String> findIdempotentResult(String userId, String operation, String key) {
        try {
            return Optional.ofNullable(jdbc.queryForObject(
                    "SELECT result_id FROM idempotency_records WHERE user_id=? AND operation_name=? AND idempotency_key=?",
                    String.class, userId, operation, key));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    @Override
    public void saveIdempotentResult(String userId, String operation, String key, String resultId, Instant createdAt) {
        jdbc.update("INSERT INTO idempotency_records(user_id,operation_name,idempotency_key,result_id,created_at) VALUES(?,?,?,?,?)",
                userId, operation, key, resultId, timestamp(createdAt));
    }

    @Override
    public Optional<PrivateTask> findOwned(String taskId, String ownerId) {
        try {
            return Optional.ofNullable(jdbc.queryForObject(
                    "SELECT * FROM private_tasks WHERE task_id=? AND owner_id=?", this::privateTask, taskId, ownerId));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    @Override
    public List<PrivateTask> findOwned(String ownerId, String keyword, ExecutionStatus status, Instant dueFrom, Instant dueTo) {
        StringBuilder sql = new StringBuilder("SELECT * FROM private_tasks WHERE owner_id=?");
        List<Object> args = new ArrayList<>();
        args.add(ownerId);
        appendFilters(sql, args, keyword, status, dueFrom, dueTo, "title", "requirement_text", "task_status", "due_at");
        sql.append(" ORDER BY due_at IS NULL, due_at, created_at, task_id");
        return jdbc.query(sql.toString(), this::privateTask, args.toArray());
    }

    @Override
    public boolean updateContent(String taskId, String ownerId, long expectedVersion, String title,
                                 String requirement, Instant dueAt, Instant updatedAt) {
        return jdbc.update("""
                UPDATE private_tasks SET title=?, requirement_text=?, due_date=IF(due_at <=> ?,due_date,NULL), due_at=?, last_edit_version=version+1, version=version+1, updated_at=?
                WHERE task_id=? AND owner_id=? AND version=?
                """, title, requirement, timestamp(dueAt), timestamp(dueAt), timestamp(updatedAt), taskId, ownerId, expectedVersion) == 1;
    }

    @Override public int resumePercent(String taskId,String ownerId) {
        return jdbc.queryForObject("SELECT resume_percent FROM private_tasks WHERE task_id=? AND owner_id=?",
                Integer.class,taskId,ownerId);
    }

    @Override
    public boolean updateProgress(String taskId, String ownerId, long expectedVersion, int progressPercent,
                                  ExecutionStatus status, Instant updatedAt) {
        return jdbc.update("""
                UPDATE private_tasks SET resume_percent=CASE WHEN ?=100 AND progress_percent<100
                    THEN progress_percent ELSE resume_percent END, progress_percent=?, task_status=?, last_edit_version=COALESCE(last_edit_version,version), version=version+1, updated_at=?
                WHERE task_id=? AND owner_id=? AND version=?
                """, progressPercent, progressPercent, status.name(), timestamp(updatedAt), taskId, ownerId, expectedVersion) == 1;
    }

    @Override
    public boolean delete(String taskId, String ownerId, long expectedVersion) {
        if (jdbc.update("DELETE FROM private_tasks WHERE task_id=? AND owner_id=? AND version=?",
                taskId, ownerId, expectedVersion) != 1) return false;
        jdbc.update("DELETE FROM task_stars WHERE task_id=?", taskId);
        return true;
    }

    @Override
    public List<MyTaskItem> findAssignedShared(String userId, String keyword, ExecutionStatus status,
                                               Instant dueFrom, Instant dueTo) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.task_id,t.title,t.requirement_text,t.due_at,t.due_date,te.execution_status,t.space_id,
                       s.name AS space_name,t.created_at,te.progress_mode,CASE te.execution_status WHEN 'NOT_STARTED' THEN 0
                        WHEN 'COMPLETED' THEN 100 ELSE te.progress_percent END AS progress_percent
                FROM shared_tasks t
                JOIN task_executors te ON te.task_id=t.task_id AND te.user_id=?
                JOIN spaces s ON s.space_id=t.space_id AND s.status='ACTIVE' AND s.archived_at IS NULL
                JOIN space_members sm ON sm.space_id=t.space_id AND sm.user_id=? AND sm.ended_at IS NULL
                WHERE t.moderation_status='VISIBLE' AND te.suspended=FALSE
                """);
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.add(userId);
        appendFilters(sql, args, keyword, status, dueFrom, dueTo,
                "t.title", "t.requirement_text", "te.execution_status", "t.due_at");
        sql.append(" ORDER BY t.due_at IS NULL, t.due_at, t.created_at, t.task_id");
        return jdbc.query(sql.toString(), this::sharedTaskItem, args.toArray());
    }

    private static void appendFilters(StringBuilder sql, List<Object> args, String keyword,
                                      ExecutionStatus status, Instant dueFrom, Instant dueTo,
                                      String titleColumn, String requirementColumn, String statusColumn,
                                      String dueColumn) {
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (LOWER(").append(titleColumn).append(") LIKE ? OR LOWER(COALESCE(")
                    .append(requirementColumn).append(",'')) LIKE ?)");
            String pattern = "%" + keyword.trim().toLowerCase() + "%";
            args.add(pattern);
            args.add(pattern);
        }
        if (status != null) {
            sql.append(" AND ").append(statusColumn).append("=?");
            args.add(status.name());
        }
        if (dueFrom != null) {
            sql.append(" AND ").append(dueColumn).append(">=?");
            args.add(timestamp(dueFrom));
        }
        if (dueTo != null) {
            sql.append(" AND ").append(dueColumn).append("<?");
            args.add(timestamp(dueTo));
        }
    }

    private PrivateTask privateTask(ResultSet result, int row) throws SQLException {
        return new PrivateTask(
                result.getString("task_id"), result.getString("owner_id"), result.getString("title"),
                result.getString("requirement_text"), instant(result, "due_at"),
                result.getInt("progress_percent"), ExecutionStatus.valueOf(result.getString("task_status")),
                TaskSource.valueOf(result.getString("source_type")), result.getLong("version"),
                instant(result, "created_at"), instant(result, "updated_at"),result.getString("progress_mode"),
                result.getObject("last_edit_version")==null?result.getLong("version"):result.getLong("last_edit_version"),result.getObject("due_date",java.time.LocalDate.class));
    }

    private MyTaskItem sharedTaskItem(ResultSet result, int row) throws SQLException {
        return new MyTaskItem(
                result.getString("task_id"), "SHARED", result.getString("title"),
                result.getString("requirement_text"), instant(result, "due_at"),
                ExecutionStatus.valueOf(result.getString("execution_status")), result.getObject("progress_percent", Integer.class),
                result.getString("space_id"), result.getString("space_name"), instant(result, "created_at"),result.getString("progress_mode"),result.getObject("due_date",java.time.LocalDate.class));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet result, String column) throws SQLException {
        Timestamp value = result.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
