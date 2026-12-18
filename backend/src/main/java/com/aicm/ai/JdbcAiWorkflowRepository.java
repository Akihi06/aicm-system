package com.aicm.ai;

import com.aicm.ai.AiModels.BatchResult;
import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.DraftView;
import com.aicm.ai.AiModels.SuggestionView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcAiWorkflowRepository implements AiWorkflowRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public JdbcAiWorkflowRepository(JdbcTemplate jdbc, ObjectMapper json) { this.jdbc = jdbc; this.json = json; }

    @Override public void insertInput(String id,String ownerId,String type,String text,byte[] image,String mediaType,LocalDate sourceDate,Instant createdAt,Instant expiresAt){
        jdbc.update("INSERT INTO ai_inputs(input_id,owner_id,input_type,original_text,original_image,image_media_type,source_message_date,created_at,expires_at) VALUES(?,?,?,?,?,?,?,?,?)",
                id,ownerId,type,text,image,mediaType,sourceDate,ts(createdAt),ts(expiresAt));
    }
    @Override public void setCalendarDate(String kind, String id, LocalDate day) {
        String sql = switch (kind) {
            case "DRAFT" -> "UPDATE ai_drafts SET due_date=? WHERE draft_id=?";
            case "SUGGESTION" -> "UPDATE ai_suggestions SET due_date=? WHERE suggestion_id=?";
            case "PRIVATE" -> "UPDATE private_tasks SET due_date=? WHERE task_id=?";
            case "SHARED" -> "UPDATE shared_tasks SET due_date=? WHERE task_id=?";
            default -> throw new IllegalArgumentException("unknown deadline type");
        };
        jdbc.update(sql,day,id);
    }
    @Override public void insertDraft(String id,String inputId,String ownerId,DraftCandidate c,Instant dueAt,Instant now){
        jdbc.update("INSERT INTO ai_drafts(draft_id,input_id,owner_id,title,requirement_text,due_at,person_hints_json,uncertain_fields_json,evidence_json,draft_status,version,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,'PENDING',0,?,?)",
                id,inputId,ownerId,c.title(),c.requirement(),ts(dueAt),write(c.personHints()),write(c.uncertainFields()),write(c.evidence()==null?Map.of():c.evidence()),ts(now),ts(now));
    }
    @Override public List<DraftView> listDrafts(String ownerId){return jdbc.query("""
            SELECT d.*,i.input_type,i.original_text,i.image_media_type FROM ai_drafts d JOIN ai_inputs i ON i.input_id=d.input_id
            WHERE d.owner_id=? AND d.draft_status<>'DELETED' ORDER BY d.created_at DESC,d.draft_id
            """,this::draft,ownerId);}
    @Override public Optional<DraftView> findDraft(String ownerId,String draftId){try{return Optional.ofNullable(jdbc.queryForObject("""
            SELECT d.*,i.input_type,i.original_text,i.image_media_type FROM ai_drafts d JOIN ai_inputs i ON i.input_id=d.input_id
            WHERE d.owner_id=? AND d.draft_id=?
            """,this::draft,ownerId,draftId));}catch(EmptyResultDataAccessException e){return Optional.empty();}}
    @Override public boolean updateDraft(String ownerId,String id,long version,String title,String requirement,Instant dueAt,String hints,String uncertain,Instant now){return jdbc.update("""
            UPDATE ai_drafts SET title=?,requirement_text=?,due_at=?,person_hints_json=?,uncertain_fields_json=?,version=version+1,updated_at=?
            WHERE owner_id=? AND draft_id=? AND version=? AND draft_status='PENDING'
            """,title,requirement,ts(dueAt),hints,uncertain,ts(now),ownerId,id,version)==1;}
    @Override public boolean markDraft(String ownerId,String id,String expected,String next,String taskId,String taskType,Instant now,long version){return jdbc.update("""
            UPDATE ai_drafts SET draft_status=?,formal_task_id=?,formal_task_type=?,version=version+1,updated_at=?
            WHERE owner_id=? AND draft_id=? AND draft_status=? AND version=?
            """,next,taskId,taskType,ts(now),ownerId,id,expected,version)==1;}
    @Override public Optional<BatchResult> findBatch(String ownerId,String key){try{String value=jdbc.queryForObject("SELECT result_json FROM ai_confirmation_batches WHERE owner_id=? AND request_key=?",String.class,ownerId,key);return Optional.of(json.readValue(value,BatchResult.class));}catch(EmptyResultDataAccessException e){return Optional.empty();}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    @Override public void insertBatch(String id,String ownerId,String key,String drafts,String result,Instant now){jdbc.update("INSERT INTO ai_confirmation_batches(batch_id,owner_id,request_key,draft_ids_json,result_json,created_at) VALUES(?,?,?,?,?,?)",id,ownerId,key,drafts,result,ts(now));}
    @Override public void insertSuggestion(String id,String inputId,String ownerId,String targetId,String targetType,long baseVersion,String title,String requirement,Instant dueAt,String changed,String evidence,Instant now){jdbc.update("""
            INSERT INTO ai_suggestions(suggestion_id,input_id,owner_id,target_task_id,target_task_type,base_version,proposed_title,proposed_requirement,proposed_due_at,changed_fields_json,evidence_json,suggestion_status,version,created_at,updated_at)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,'PENDING',0,?,?)
            """,id,inputId,ownerId,targetId,targetType,baseVersion,title,requirement,ts(dueAt),changed,evidence,ts(now),ts(now));}
    @Override public List<SuggestionView> listSuggestions(String ownerId){return jdbc.query("SELECT * FROM ai_suggestions WHERE owner_id=? ORDER BY created_at DESC,suggestion_id",this::suggestion,ownerId);}
    @Override public Optional<SuggestionView> findSuggestion(String ownerId,String id){try{return Optional.ofNullable(jdbc.queryForObject("SELECT * FROM ai_suggestions WHERE owner_id=? AND suggestion_id=?",this::suggestion,ownerId,id));}catch(EmptyResultDataAccessException e){return Optional.empty();}}
    @Override public boolean updateSuggestion(String ownerId,String id,long version,String title,String requirement,Instant dueAt,String changed,Instant now){return jdbc.update("""
            UPDATE ai_suggestions SET proposed_title=?,proposed_requirement=?,proposed_due_at=?,changed_fields_json=?,version=version+1,updated_at=?
            WHERE owner_id=? AND suggestion_id=? AND version=? AND suggestion_status='PENDING'
            """,title,requirement,ts(dueAt),changed,ts(now),ownerId,id,version)==1;}
    @Override public boolean markSuggestion(String ownerId,String id,long version,String expected,String next,Instant now){return jdbc.update("UPDATE ai_suggestions SET suggestion_status=?,version=version+1,updated_at=? WHERE owner_id=? AND suggestion_id=? AND version=? AND suggestion_status=?",next,ts(now),ownerId,id,version,expected)==1;}

    private DraftView draft(ResultSet r,int row)throws SQLException{return new DraftView(r.getString("draft_id"),r.getString("input_id"),r.getString("input_type"),r.getString("original_text"),r.getString("image_media_type"),r.getString("title"),r.getString("requirement_text"),instant(r,"due_at"),readList(r.getString("person_hints_json")),readList(r.getString("uncertain_fields_json")),readMap(r.getString("evidence_json")),r.getString("draft_status"),r.getString("formal_task_id"),r.getString("formal_task_type"),r.getLong("version"),instant(r,"created_at"),instant(r,"updated_at"),r.getObject("due_date",LocalDate.class));}
    private SuggestionView suggestion(ResultSet r,int row)throws SQLException{return new SuggestionView(r.getString("suggestion_id"),r.getString("input_id"),r.getString("target_task_id"),r.getString("target_task_type"),r.getLong("base_version"),r.getString("proposed_title"),r.getString("proposed_requirement"),instant(r,"proposed_due_at"),readList(r.getString("changed_fields_json")),readMap(r.getString("evidence_json")),r.getString("suggestion_status"),r.getLong("version"),instant(r,"created_at"),instant(r,"updated_at"),r.getObject("due_date",LocalDate.class));}
    String write(Object value){try{return json.writeValueAsString(value==null?List.of():value);}catch(JsonProcessingException e){throw new IllegalArgumentException(e);}}
    private List<String> readList(String value){try{return json.readValue(value,new TypeReference<>(){});}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private Map<String,String> readMap(String value){try{return json.readValue(value,new TypeReference<>(){});}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private static Timestamp ts(Instant value){return value==null?null:Timestamp.from(value);}
    private static Instant instant(ResultSet r,String col)throws SQLException{Timestamp value=r.getTimestamp(col);return value==null?null:value.toInstant();}
}
