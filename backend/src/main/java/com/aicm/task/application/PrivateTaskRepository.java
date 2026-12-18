package com.aicm.task.application;

import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.PrivateTask;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PrivateTaskRepository {
    void insert(PrivateTask task);
    Optional<String> findIdempotentResult(String userId, String operation, String key);
    void saveIdempotentResult(String userId, String operation, String key, String resultId, Instant createdAt);
    Optional<PrivateTask> findOwned(String taskId, String ownerId);
    List<PrivateTask> findOwned(String ownerId, String keyword, ExecutionStatus status, Instant dueFrom, Instant dueTo);
    boolean updateContent(String taskId, String ownerId, long expectedVersion, String title, String requirement, Instant dueAt, Instant updatedAt);
    int resumePercent(String taskId,String ownerId);
    boolean updateProgress(String taskId, String ownerId, long expectedVersion, int progressPercent, ExecutionStatus status, Instant updatedAt);
    boolean delete(String taskId, String ownerId, long expectedVersion);
    List<MyTaskItem> findAssignedShared(String userId, String keyword, ExecutionStatus status, Instant dueFrom, Instant dueTo);

    record MyTaskItem(
            String id,
            String source,
            String title,
            String requirement,
            Instant dueAt,
            ExecutionStatus status,
            Integer progressPercent,
            String spaceId,
            String spaceName,
            Instant createdAt, String progressMode, java.time.LocalDate dueDate
    ) { }
}
