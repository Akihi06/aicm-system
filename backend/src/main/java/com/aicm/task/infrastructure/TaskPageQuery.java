package com.aicm.task.infrastructure;

import com.aicm.task.application.PrivateTaskService.MyTaskView;
import com.aicm.task.domain.ExecutionStatus;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TaskPageQuery {
    private final NamedParameterJdbcTemplate jdbc;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String BASE = """
        FROM (
          SELECT task_id,'PRIVATE' AS origin,title,requirement_text,due_at,due_date,task_status AS state,
                 progress_percent,NULL AS space_id,NULL AS space_name,version,created_at,
                 NULL AS personal_version,NULL AS team_size,NULL AS team_done,progress_mode,COALESCE(last_edit_version,version) AS last_edit_version
            FROM private_tasks WHERE owner_id=:user
          UNION ALL
          SELECT t.task_id,'SHARED',t.title,t.requirement_text,t.due_at,t.due_date,e.execution_status,
                 CASE e.execution_status WHEN 'NOT_STARTED' THEN 0 WHEN 'COMPLETED' THEN 100 ELSE e.progress_percent END,
                 t.space_id,s.name,t.version,t.created_at,e.version,
                 (SELECT COUNT(*) FROM task_executors team WHERE team.task_id=t.task_id),
                 (SELECT COUNT(*) FROM task_executors team WHERE team.task_id=t.task_id AND team.execution_status='COMPLETED'),e.progress_mode,COALESCE(t.last_edit_version,t.version)
            FROM task_executors e JOIN shared_tasks t ON t.task_id=e.task_id
            JOIN spaces s ON s.space_id=t.space_id AND s.status='ACTIVE' AND s.archived_at IS NULL
            JOIN space_members m ON m.space_id=t.space_id AND m.user_id=e.user_id AND m.ended_at IS NULL
            WHERE e.user_id=:user AND t.moderation_status='VISIBLE' AND e.suspended=FALSE
        ) mine LEFT JOIN task_stars fav ON fav.owner_id=:user AND fav.task_id=mine.task_id
        """;
    private static final String PENDING = "state<>'COMPLETED'";
    private static final String SOON = PENDING + " AND due_at BETWEEN :now AND :soon";
    private static final Map<String,String> VIEWS = Map.of(
            "all","1=1", "pending",PENDING, "done","state='COMPLETED'",
            "overdue",PENDING+" AND due_at<:now", "today",PENDING+" AND due_at>=:now AND due_at<:tomorrow",
            "upcoming",PENDING+" AND due_at>=:tomorrow AND due_at<:nextWeek", "soon",SOON);
    public record Filter(@Min(1) int page, @Min(1) @Max(100) int size,
                         @NotNull @Pattern(regexp="all|pending|done|overdue|today|upcoming|soon") String view,
                         String source, String status, LocalDate dueFrom, LocalDate dueTo,
                         @Size(max=4000) String keyword, String sort, @Size(max=10000) List<UUID> stars, LocalDate calendarMonth, LocalDate selectedDay) {}
    public record Page(List<MyTaskView> items, long total, long page, Map<String,Long> counts, MyTaskView nearest, List<String> starred, Map<String,Integer> days) {}

    public TaskPageQuery(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly=true)
    public Page fetch(String user, Filter filter) {
        Instant now = Instant.now();
        LocalDate today = now.atZone(ZONE).toLocalDate();
        var args = new MapSqlParameterSource("user", user)
                .addValue("now", Timestamp.from(now)).addValue("soon", Timestamp.from(now.plusSeconds(86400)))
                .addValue("tomorrow", start(today.plusDays(1))).addValue("nextWeek", start(today.plusDays(8)));
        StringJoiner aggregates = new StringJoiner(",");
        VIEWS.forEach((name,condition) -> aggregates.add("COUNT(CASE WHEN "+condition+" THEN 1 END) AS n_"+name));
        var counts = jdbc.queryForObject("SELECT "+aggregates+" "+BASE, args, (rs,n) -> {
            Map<String,Long> map = new HashMap<>();
            for (String key : VIEWS.keySet()) map.put(key, rs.getLong("n_"+key));
            return map;
        });
        var nearest = jdbc.query("SELECT mine.*,fav.starred "+BASE+" WHERE "+SOON+" ORDER BY due_at,mine.task_id LIMIT 1",
                args, (rs,n) -> mapRow(rs, now)).stream().findFirst().orElse(null);
        String where = " WHERE " + VIEWS.get(filter.view());
        if (filter.source()!=null && !filter.source().isBlank()) {
            where += " AND origin=:origin";
            args.addValue("origin",filter.source());
        }
        if (filter.status()!=null && !filter.status().isBlank()) {
            where += " AND state=:state";
            args.addValue("state", filter.status());
        }
        if (filter.keyword()!=null && !filter.keyword().isBlank()) {
            where += " AND (LOCATE(:term,title)>0 OR LOCATE(:term,requirement_text)>0 OR LOCATE(:term,space_name)>0)";
            args.addValue("term", filter.keyword().strip());
        }
        if (filter.dueFrom()!=null) {
            where += " AND due_at>=:fromDay";
            args.addValue("fromDay", start(filter.dueFrom()));
        }
        if (filter.dueTo()!=null) {
            where += " AND due_at<:untilDay";
            args.addValue("untilDay", start(filter.dueTo().plusDays(1)));
        }
        Map<String,Integer> days=new HashMap<>();
        if(filter.calendarMonth()!=null) {
            LocalDate month=filter.calendarMonth().withDayOfMonth(1);
            args.addValue("monthStart",start(month)).addValue("monthEnd",start(month.plusMonths(1)));
            where+=" AND due_at>=:monthStart AND due_at<:monthEnd";
            // Use the same display zone as the list even when the database session is in UTC.
            jdbc.query("SELECT due_at "+BASE+where,args,(org.springframework.jdbc.core.RowCallbackHandler)
                    rs->days.merge(rs.getTimestamp(1).toInstant().atZone(ZONE).toLocalDate().toString(),1,Integer::sum));
            if(filter.selectedDay()!=null) {
                LocalDate day=filter.selectedDay();
                args.addValue("selectedStart",start(day)).addValue("selectedEnd",start(day.plusDays(1)));
                where+=" AND due_at>=:selectedStart AND due_at<:selectedEnd";
            }
        }
        long total = jdbc.queryForObject("SELECT COUNT(*) "+BASE+where, args, Long.class);
        long page = Math.min(filter.page(), Math.max(1, (total+filter.size()-1)/filter.size()));
        String order = "due_at IS NULL,due_at,created_at DESC,mine.task_id";
        if ("created".equals(filter.sort())) order = "created_at DESC,mine.task_id";
        else if ("important".equals(filter.sort())) {
            order = "COALESCE(fav.starred,0) DESC," + order;
        } else order = "(state='COMPLETED')," + order;
        args.addValue("size",filter.size()).addValue("offset",(page-1)*filter.size());
        List<String> starred = new ArrayList<>();
        var rows = jdbc.query("SELECT mine.*,fav.starred "+BASE+where+" ORDER BY "+order+" LIMIT :size OFFSET :offset",
                args, (rs,n) -> {
                    if(rs.getBoolean("starred")) starred.add(rs.getString("task_id"));
                    return mapRow(rs, now);
                });
        return new Page(rows, total, page, counts, nearest, starred, days);
    }

    @Transactional
    public void star(String user,UUID id,boolean enabled) {
        var args=new MapSqlParameterSource("user",user).addValue("task",id.toString()).addValue("enabled",enabled);
        if (jdbc.queryForObject("SELECT COUNT(*) "+BASE+" WHERE mine.task_id=:task",args,Integer.class)==0)
            throw new com.aicm.task.application.TaskException("TASK-INVISIBLE",org.springframework.http.HttpStatus.NOT_FOUND,"这条事项已不可用");
        jdbc.update("""
            INSERT INTO task_stars(owner_id,task_id,starred) VALUES(:user,:task,:enabled)
            ON DUPLICATE KEY UPDATE starred=VALUES(starred)
            """,args);
    }

    @Transactional
    public void importStars(String user,List<UUID> ids) {
        if(ids.isEmpty()) return;
        var args=new MapSqlParameterSource("user",user)
                .addValue("ids",ids.stream().map(UUID::toString).distinct().toList());
        // An explicit unstar is a tombstone. Import from another browser cannot reverse it.
        jdbc.update("INSERT IGNORE INTO task_stars(owner_id,task_id,starred) SELECT :user,mine.task_id,TRUE "+
                BASE+" WHERE mine.task_id IN (:ids) AND fav.owner_id IS NULL",args);
    }

    private static Timestamp start(LocalDate day) { return Timestamp.from(day.atStartOfDay(ZONE).toInstant()); }

    private static MyTaskView mapRow(java.sql.ResultSet rs, Instant now) throws java.sql.SQLException {
        Timestamp date = rs.getTimestamp("due_at");
        Instant due = date == null ? null : date.toInstant();
        ExecutionStatus status = ExecutionStatus.valueOf(rs.getString("state"));
        String deadline = status == ExecutionStatus.COMPLETED ? "COMPLETED" : due == null ? "NO_DEADLINE"
                : due.isBefore(now) ? "OVERDUE" : due.isAfter(now.plusSeconds(86400)) ? "ACTIVE" : "DUE_SOON";
        return new MyTaskView(rs.getString("task_id"), rs.getString("origin"), rs.getString("title"),
                rs.getString("requirement_text"), due, status, rs.getObject("progress_percent",Integer.class),
                rs.getString("space_id"), rs.getString("space_name"), rs.getObject("version", Long.class),
                rs.getTimestamp("created_at").toInstant(), deadline,rs.getObject("personal_version",Long.class),
                rs.getObject("team_size",Integer.class),rs.getObject("team_done",Integer.class),rs.getString("progress_mode"),rs.getObject("last_edit_version",Long.class),rs.getObject("due_date",LocalDate.class));
    }
}
