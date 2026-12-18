package com.aicm.ai;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class AiModels {
    private AiModels() { }

    public record DraftCandidate(String title, String dueAt, String requirement,
                                 List<String> personHints, List<String> uncertainFields,
                                 Map<String, String> evidence) { }
    public record Extraction(List<DraftCandidate> drafts) { }
    public record UpdateCandidate(List<String> changedFields, String title, String dueAt,
                                  String requirement, Map<String, String> evidence,
                                  boolean related, String explanation) { }
    public record ParseOutcome(boolean success, List<DraftCandidate> drafts,
                               String message, String code) {
        public static ParseOutcome success(List<DraftCandidate> drafts) {
            return new ParseOutcome(true, drafts, null, null);
        }
        public static ParseOutcome failure(String code, String message) {
            return new ParseOutcome(false, List.of(), message, code);
        }
    }
    public record ExtractionResult(String inputId, boolean success, List<DraftView> drafts,
                                   String message, String code) { }
    public record SuggestionResult(String inputId, boolean success, SuggestionView suggestion,
                                   String message, String code) { }
    public record DraftView(String id, String inputId, String inputType, String originalText,
                            String imageMediaType, String title, String requirement, Instant dueAt,
                            List<String> personHints, List<String> uncertainFields,
                            Map<String, String> evidence, String status, String formalTaskId,
                            String formalTaskType, long version, Instant createdAt, Instant updatedAt, LocalDate dueDate) { }
    public record SuggestionView(String id, String inputId, String targetTaskId, String targetTaskType,
                                 long baseVersion, String proposedTitle, String proposedRequirement,
                                 Instant proposedDueAt, List<String> changedFields,
                                 Map<String, String> evidence, String status, long version,
                                 Instant createdAt, Instant updatedAt, LocalDate dueDate) { }
    public record ConfirmedTask(String draftId, String taskId, String taskType) { }
    public record BatchResult(String batchId, List<ConfirmedTask> tasks, String requestHash) { }
    public record TextInput(String rawContent, LocalDate sourceMessageDate) { }
}
