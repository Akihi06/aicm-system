package com.aicm.ai;

import com.aicm.ai.AiModels.BatchResult;
import com.aicm.ai.AiModels.DraftCandidate;
import com.aicm.ai.AiModels.DraftView;
import com.aicm.ai.AiModels.SuggestionView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AiWorkflowRepository {
    void insertInput(String id, String ownerId, String type, String text, byte[] image, String mediaType,
                     LocalDate sourceDate, Instant createdAt, Instant expiresAt);
    void setCalendarDate(String kind, String id, LocalDate day);
    void insertDraft(String id, String inputId, String ownerId, DraftCandidate candidate, Instant dueAt, Instant now);
    List<DraftView> listDrafts(String ownerId);
    Optional<DraftView> findDraft(String ownerId, String draftId);
    boolean updateDraft(String ownerId, String draftId, long version, String title, String requirement,
                        Instant dueAt, String personHintsJson, String uncertaintiesJson, Instant now);
    boolean markDraft(String ownerId, String draftId, String expectedStatus, String nextStatus,
                      String taskId, String taskType, Instant now, long version);
    Optional<BatchResult> findBatch(String ownerId, String requestKey);
    void insertBatch(String id, String ownerId, String requestKey, String draftIdsJson, String resultJson, Instant now);
    void insertSuggestion(String id, String inputId, String ownerId, String targetId, String targetType,
                          long baseVersion, String title, String requirement, Instant dueAt,
                          String changedFieldsJson, String evidenceJson, Instant now);
    List<SuggestionView> listSuggestions(String ownerId);
    Optional<SuggestionView> findSuggestion(String ownerId, String suggestionId);
    boolean updateSuggestion(String ownerId, String id, long version, String title, String requirement,
                             Instant dueAt, String changedFieldsJson, Instant now);
    boolean markSuggestion(String ownerId, String id, long version, String expectedStatus, String nextStatus, Instant now);
}
