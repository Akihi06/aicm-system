package com.aicm.ai;

import com.aicm.audit.AuditLog;

import com.aicm.ai.AiModels.BatchResult;
import com.aicm.ai.AiModels.ConfirmedTask;
import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.DraftView;
import com.aicm.ai.AiModels.ExtractionResult;
import com.aicm.ai.AiModels.ParseOutcome;
import com.aicm.ai.AiModels.SuggestionResult;
import com.aicm.ai.AiModels.SuggestionView;
import com.aicm.ai.AiModels.UpdateCandidate;
import com.aicm.space.application.CollaborationService;
import com.aicm.task.application.PrivateTaskService;
import com.aicm.task.application.TaskException;
import com.aicm.task.domain.ExecutionMode;
import com.aicm.task.domain.TaskSource;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiWorkflowService {
    private final AuditLog auditLog;
    private static final Set<String> UPDATE_FIELDS = Set.of("title", "dueAt", "requirement");
    private final AiWorkflowRepository repository;
    private final AiParseService parser;
    private final PrivateTaskService privateTasks;
    private final CollaborationService collaboration;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public AiWorkflowService(AiWorkflowRepository repository, AiParseService parser,
                             PrivateTaskService privateTasks, CollaborationService collaboration,
                             ObjectMapper json, AuditLog auditLog) {
        this(repository, parser, privateTasks, collaboration, json, Clock.systemUTC(), auditLog);
    }
    AiWorkflowService(AiWorkflowRepository repository,AiParseService parser,PrivateTaskService privateTasks,
                      CollaborationService collaboration,ObjectMapper json,Clock clock,AuditLog auditLog){this.auditLog=auditLog;this.repository=repository;this.parser=parser;this.privateTasks=privateTasks;this.collaboration=collaboration;this.json=json;this.clock=clock;}

    @Transactional
    public ExtractionResult extractText(String ownerId,String raw,LocalDate sourceDate){
        if(raw==null||raw.isBlank()||raw.length()>4000)throw bad("AI-INPUT-INVALID","通知文字需为1到4000个字符");
        String inputId=id(); Instant now=clock.instant();
        repository.insertInput(inputId,ownerId,"TEXT",raw,null,null,sourceDate,now,now.plusSeconds(7*24*3600));
        ParseOutcome outcome=parser.parseText(raw,sourceDate);
        if(!outcome.success())return new ExtractionResult(inputId,false,List.of(),outcome.message(),outcome.code());
        List<DraftView> created=persistCandidates(ownerId,inputId,outcome.drafts(),raw,sourceDate,now);
        return new ExtractionResult(inputId,true,created,null,null);
    }

    @Transactional
    public ExtractionResult extractImage(String ownerId,byte[] bytes,String mediaType,LocalDate sourceDate){
        if(bytes==null||bytes.length==0||bytes.length>5*1024*1024)throw bad("AI-IMAGE-SIZE","截图须小于5MB");
        if(!List.of("image/png","image/jpeg").contains(mediaType))throw bad("AI-IMAGE-TYPE","仅支持PNG或JPG截图");
        String inputId=id(); Instant now=clock.instant();
        repository.insertInput(inputId,ownerId,"IMAGE",null,bytes,mediaType,sourceDate,now,now.plusSeconds(7*24*3600));
        ParseOutcome outcome=parser.parseImage(bytes,mediaType,sourceDate);
        if(!outcome.success())return new ExtractionResult(inputId,false,List.of(),outcome.message(),outcome.code());
        return new ExtractionResult(inputId,true,persistCandidates(ownerId,inputId,outcome.drafts(),null,sourceDate,now),null,null);
    }

    public List<DraftView> listDrafts(String ownerId){return repository.listDrafts(ownerId);}

    @Transactional
    public DraftView updateDraft(String ownerId,String draftId,long version,String title,String requirement,String dueAt,List<String> hints,List<String> uncertainties){
        DraftView current=requireDraft(ownerId,draftId); if(!"PENDING".equals(current.status()))throw conflict("草稿已被处理");
        validateDraft(title,requirement);
        if(!repository.updateDraft(ownerId,draftId,version,title.trim(),blankToNull(requirement),checkedTime(dueAt),write(safe(hints)),write(safe(uncertainties)),clock.instant()))throw conflict("草稿已更新，请刷新后重试");
        repository.setCalendarDate("DRAFT",draftId,calendarDate(dueAt));
        return requireDraft(ownerId,draftId);
    }

    @Transactional
    public void deleteDraft(String ownerId,String draftId){
        var draft = requireDraft(ownerId,draftId);
        if(!repository.markDraft(ownerId,draftId,"PENDING","DELETED",null,null,clock.instant(),draft.version()))throw conflict("草稿已被处理");
    }

    public record Assignment(ExecutionMode executionMode,List<String> executorIds) {}

    @Transactional
    public BatchResult confirm(String ownerId,String requestKey,List<String> draftIds,String destination,
                               String spaceId,ExecutionMode mode,List<String> executorIds,Map<String,Assignment> assignments, Map<String,Long> versions){
        validateKey(requestKey);

        List<String> ids=draftIds==null?List.of():new ArrayList<>(new LinkedHashSet<>(draftIds));
        if(ids.isEmpty()||ids.size()>20)throw bad("AI-BATCH-SIZE","每次须选择1到20条草稿");
        if (versions == null || !versions.keySet().equals(Set.copyOf(ids)) || ids.size() != draftIds.size())
            throw conflict("请刷新草稿并逐条核对版本后再确认");
        String target=destination==null||destination.isBlank()?"PRIVATE":destination.toUpperCase();
        if(!List.of("PRIVATE","SHARED").contains(target))throw bad("AI-DESTINATION","保存位置不合法");
        String signature = write(java.util.Arrays.asList(ids, target, spaceId, mode, executorIds,
                assignments == null ? null : new java.util.TreeMap<>(assignments), new java.util.TreeMap<>(versions)));
        String hash;
        try {
            hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(signature.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        var previous = repository.findBatch(ownerId, requestKey);
        if (previous.isPresent()) {
            if (!hash.equals(previous.get().requestHash())) throw conflict("该请求编号已用于其他内容，请核对原批次结果");
            return previous.get();
        }
        List<DraftView> drafts=ids.stream().map(value->requireDraft(ownerId,value)).toList();
        for (DraftView d : drafts) {
            if (!Long.valueOf(d.version()).equals(versions.get(d.id())))
                throw conflict("草稿已在其他窗口更新，请重新核对后再确认。本次未创建任何事项。");
            if (!d.uncertainFields().isEmpty()) throw bad("AI-UNCERTAIN","请先核对草稿中的不确定信息");
        }
        drafts.forEach(d->{if(!"PENDING".equals(d.status()))throw conflict("草稿已被处理");validateDraft(d.title(),d.requirement());});
        if ("SHARED".equals(target) && assignments!=null && !assignments.keySet().equals(Set.copyOf(ids)))
            throw bad("AI-SHARED-CONFIG","请为每条选中的草稿单独指定执行人");
        List<ConfirmedTask> created=new ArrayList<>();
        for(DraftView draft:drafts){
            String itemKey=UUID.nameUUIDFromBytes((requestKey+":"+draft.id()).getBytes(StandardCharsets.UTF_8)).toString();
            String taskId;
            if("PRIVATE".equals(target))taskId=privateTasks.create(ownerId,itemKey,draft.title(),draft.requirement(),boundary(draft.dueDate(),draft.dueAt()),TaskSource.AI_CONFIRMED).id();
            else{
                Assignment item=assignments==null?new Assignment(mode,executorIds):assignments.get(draft.id());
                if(spaceId==null||item==null||item.executionMode()==null||item.executorIds()==null||item.executorIds().isEmpty())throw bad("AI-SHARED-CONFIG","创建共享事项前须选择空间、执行方式和执行人员");
                taskId=collaboration.createSharedTask(ownerId,itemKey,spaceId,draft.title(),draft.requirement(),boundary(draft.dueDate(),draft.dueAt()),item.executionMode(),item.executorIds()).task().id();
            }
            if (draft.dueDate()!=null) repository.setCalendarDate(target,taskId,draft.dueDate());
            if(!repository.markDraft(ownerId,draft.id(),"PENDING","CREATED",taskId,target,clock.instant(),draft.version()))throw conflict("草稿状态已变化");
            auditLog.record(ownerId, "AI_DRAFT_CONFIRMED", target + "_TASK", taskId);
            created.add(new ConfirmedTask(draft.id(),taskId,target));
        }
        BatchResult result=new BatchResult(id(),List.copyOf(created),hash);
        repository.insertBatch(result.batchId(),ownerId,requestKey,write(ids),write(result),clock.instant());
        return result;
    }

    @Transactional
    public SuggestionResult suggestUpdate(String ownerId,String targetType,String targetId,String raw,LocalDate sourceDate){
        if(raw==null||raw.isBlank()||raw.length()>4000)throw bad("AI-INPUT-INVALID","补充通知需为1到4000个字符");
        CurrentTarget target=currentTarget(ownerId,targetType,targetId);
        String inputId=id();Instant now=clock.instant();repository.insertInput(inputId,ownerId,"TEXT",raw,null,null,sourceDate,now,now.plusSeconds(7*24*3600));
        return persistSuggestion(ownerId,inputId,target,parser.parseUpdate(raw,sourceDate,write(target.current())),raw,sourceDate,now);
    }

    @Transactional
    public SuggestionResult suggestUpdateImage(String ownerId,String targetType,String targetId,byte[] image,String mediaType,LocalDate sourceDate){
        if(image==null||image.length==0||image.length>5*1024*1024)throw bad("AI-IMAGE-SIZE","截图须小于5MB");
        if(!List.of("image/png","image/jpeg").contains(mediaType))throw bad("AI-IMAGE-TYPE","仅支持PNG或JPG截图");
        CurrentTarget target=currentTarget(ownerId,targetType,targetId);
        String inputId=id();Instant now=clock.instant();repository.insertInput(inputId,ownerId,"IMAGE",null,image,mediaType,sourceDate,now,now.plusSeconds(7*24*3600));
        return persistSuggestion(ownerId,inputId,target,parser.parseUpdateImage(image,mediaType,sourceDate,write(target.current())),null,sourceDate,now);
    }

    private SuggestionResult persistSuggestion(String ownerId,String inputId,CurrentTarget target,UpdateCandidate candidate,String raw,LocalDate sourceDate,Instant now){
        UpdateCandidate c = AiNoticePolicy.update(candidate,target.current(),raw,referenceDate(sourceDate,now));
        if(c==null)return new SuggestionResult(inputId,false,null,"AI 暂时不可用，已有事项未改变","AI-UNAVAILABLE");
        List<String> fields=c.changedFields()==null?List.of():c.changedFields().stream().filter(UPDATE_FIELDS::contains).distinct().toList();
        if(!c.related()||fields.isEmpty())return new SuggestionResult(inputId,false,null,c.explanation()==null?"通知无关或没有明确变更":c.explanation(),"AI-NO-CHANGE");
        String suggestionId=id();repository.insertSuggestion(suggestionId,inputId,ownerId,target.id(),target.type(),target.version(),c.title(),c.requirement(),parseInstant(c.dueAt()),write(fields),write(c.evidence()==null?Map.of():c.evidence()),now);
        if (calendarDate(c.dueAt()) != null) repository.setCalendarDate("SUGGESTION",suggestionId,calendarDate(c.dueAt()));
        return new SuggestionResult(inputId,true,requireSuggestion(ownerId,suggestionId),null,null);
    }

    private CurrentTarget currentTarget(String ownerId,String targetType,String targetId){
        String type=targetType==null?"":targetType.toUpperCase();
        if("PRIVATE".equals(type)){var task=privateTasks.get(ownerId,targetId);return new CurrentTarget(type,targetId,task.version(),Map.of("title",task.title(),"requirement",task.requirement()==null?"":task.requirement(),"dueAt",task.dueAt()==null?"":task.dueAt().toString()));}
        if("SHARED".equals(type)){var task=collaboration.getEditableTask(ownerId,targetId).task();return new CurrentTarget(type,targetId,task.version(),Map.of("title",task.title(),"requirement",task.requirement()==null?"":task.requirement(),"dueAt",task.dueAt()==null?"":task.dueAt().toString()));}
        throw bad("AI-TARGET-TYPE","事项类型不合法");
    }

    public List<SuggestionView> listSuggestions(String ownerId){return repository.listSuggestions(ownerId);}
    @Transactional public SuggestionView updateSuggestion(String ownerId,String id,long version,String title,String requirement,String dueAt,List<String> changedFields){
        SuggestionView current=requireSuggestion(ownerId,id);if(!"PENDING".equals(current.status()))throw conflict("建议已被处理");
        List<String> fields=safe(changedFields).stream().filter(UPDATE_FIELDS::contains).distinct().toList();if(fields.isEmpty())throw bad("AI-NO-CHANGE","至少保留一个建议字段");
        if(fields.contains("title"))validateDraft(title,requirement);
        if(!repository.updateSuggestion(ownerId,id,version,title,blankToNull(requirement),checkedTime(dueAt),write(fields),clock.instant()))throw conflict("建议已更新，请刷新后重试");repository.setCalendarDate("SUGGESTION",id,calendarDate(dueAt));return requireSuggestion(ownerId,id);
    }
    @Transactional public Object applySuggestion(String ownerId,String id,long version){
        SuggestionView s=requireSuggestion(ownerId,id);if(!"PENDING".equals(s.status()))throw conflict("建议已被处理");Set<String> f=Set.copyOf(s.changedFields());Object result;
        if("PRIVATE".equals(s.targetTaskType()))result=privateTasks.applySuggestion(ownerId,s.targetTaskId(),s.baseVersion(),f.contains("title")?s.proposedTitle():null,s.proposedRequirement(),f.contains("requirement"),boundary(s.dueDate(),s.proposedDueAt()),f.contains("dueAt"));
        else result=collaboration.updateTask(ownerId,s.targetTaskId(),s.baseVersion(),UUID.randomUUID().toString(),f.contains("title")?s.proposedTitle():null,s.proposedRequirement(),f.contains("requirement"),boundary(s.dueDate(),s.proposedDueAt()),f.contains("dueAt"));
        if (f.contains("dueAt")) repository.setCalendarDate(s.targetTaskType(),s.targetTaskId(),s.dueDate());
        if(!repository.markSuggestion(ownerId,id,version,"PENDING","APPLIED",clock.instant()))throw conflict("建议状态已变化");
        auditLog.record(ownerId, "AI_SUGGESTION_APPLIED", s.targetTaskType() + "_TASK", s.targetTaskId());
        return result;
    }
    @Transactional public void discardSuggestion(String ownerId,String id,long version){requireSuggestion(ownerId,id);if(!repository.markSuggestion(ownerId,id,version,"PENDING","DISCARDED",clock.instant()))throw conflict("建议状态已变化");}

    private static LocalDate referenceDate(LocalDate date, Instant now) {
        return date != null ? date : now.atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate();
    }

    private List<DraftView> persistCandidates(String ownerId, String inputId, List<DraftCandidate> candidates,
                                              String raw, LocalDate date, Instant now) {
        List<DraftView> result = new ArrayList<>();
        for (DraftCandidate draft : candidates) {
            var c = AiNoticePolicy.draft(draft, raw, referenceDate(date,now), candidates.size() == 1);
            String draftId = id();
            repository.insertDraft(draftId, inputId, ownerId, c, parseInstant(c.dueAt()), now);
            if (calendarDate(c.dueAt()) != null) repository.setCalendarDate("DRAFT",draftId,calendarDate(c.dueAt()));
            result.add(requireDraft(ownerId, draftId));
        }
        return result;
    }
    private DraftView requireDraft(String ownerId,String id){return repository.findDraft(ownerId,id).orElseThrow(()->new TaskException("AI-DRAFT-404",HttpStatus.NOT_FOUND,"AI草稿不存在或无权访问"));}
    private SuggestionView requireSuggestion(String ownerId,String id){return repository.findSuggestion(ownerId,id).orElseThrow(()->new TaskException("AI-SUGGESTION-404",HttpStatus.NOT_FOUND,"AI建议不存在或无权访问"));}
    private static void validateDraft(String title,String requirement){if(title==null||title.isBlank()||title.trim().length()>100)throw bad("AI-DRAFT-TITLE","草稿标题需为1到100个字符");if(requirement!=null&&requirement.length()>2000)throw bad("AI-DRAFT-REQUIREMENT","草稿要求不能超过2000个字符");}
    private static LocalDate calendarDate(String value) {
        if (value == null || value.length()!=10) return null;
        try { return LocalDate.parse(value); } catch (DateTimeParseException ignored) { return null; }
    }
    private static Instant checkedTime(String value) {
        Instant parsed=parseInstant(value);
        if (value!=null && !value.isBlank() && parsed==null && calendarDate(value)==null)
            throw bad("AI-DATE-FORMAT","截止时间格式不正确");
        return parsed;
    }
    private static Instant boundary(LocalDate day, Instant exact) {
        return day==null ? exact : day.plusDays(1).atStartOfDay(java.time.ZoneId.of("Asia/Shanghai")).toInstant().minusMillis(1);
    }
    private static Instant parseInstant(String value){if(value==null||value.isBlank())return null;try{return Instant.parse(value);}catch(DateTimeParseException ignored){try{return OffsetDateTime.parse(value).toInstant();}catch(DateTimeParseException e){return null;}}}
    private String write(Object value){try{return json.writeValueAsString(value);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
    private static <T> List<T> safe(List<T> value){return value==null?List.of():value;}
    private static String blankToNull(String value){return value==null||value.isBlank()?null:value.trim();}
    private static String id(){return UUID.randomUUID().toString();}
    private static void validateKey(String key){try{UUID.fromString(key);}catch(Exception e){throw bad("IDEMPOTENCY-KEY-INVALID","Idempotency-Key必须是UUID");}}
    private static TaskException bad(String code,String message){return new TaskException(code,HttpStatus.BAD_REQUEST,message);}
    private static TaskException conflict(String message){return new TaskException("AI-409",HttpStatus.CONFLICT,message);}
    private record CurrentTarget(String type,String id,long version,Map<String,String> current){}
}
