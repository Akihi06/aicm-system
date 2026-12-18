package com.aicm.space.application;

import com.aicm.notification.domain.Notification;
import com.aicm.space.domain.Space;
import com.aicm.space.domain.SpaceRole;
import com.aicm.space.domain.SpaceInvitation;
import com.aicm.space.domain.SpaceMember;
import com.aicm.space.domain.SpaceChangeRecord;
import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.ExecutionMode;
import com.aicm.task.domain.SharedTask;
import com.aicm.task.domain.TaskChangeRecord;
import com.aicm.task.domain.TaskComment;
import com.aicm.task.domain.TaskExecutor;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CollaborationRepository {
    void insertSpace(Space space);
    Optional<Space> findSpace(String id);
    List<Space> findSpacesForUser(String userId);
    boolean updateSpace(String id, long expectedVersion, String name, String description, Instant updatedAt);
    boolean dissolveSpace(String id, long expectedVersion, Instant dissolvedAt);
    void deleteNotificationsForSpace(String spaceId);
    void deleteTasksForSpace(String spaceId);

    void insertMember(SpaceMember member);
    void activateMember(SpaceMember member);
    Optional<SpaceMember> findActiveMember(String spaceId, String userId);
    List<SpaceMember> findActiveMembers(String spaceId);
    boolean endMember(String spaceId, String userId, Instant endedAt);
    void endAllMembers(String spaceId, Instant endedAt);
    void insertSpaceChange(SpaceChangeRecord change);
    List<SpaceChangeRecord> findSpaceChanges(String spaceId);

    Optional<String> findAccountId(String normalizedUsername);
    Optional<String> findUsername(String userId);
    boolean isSystemAdmin(String userId);
    void insertInvitation(SpaceInvitation invitation);
    Optional<SpaceInvitation> findInvitation(String id);
    Optional<SpaceInvitation> findPendingInvitation(String spaceId, String inviteeId);
    boolean hasActivePlatformRestriction(String spaceId, String userId);
    List<SpaceInvitation> findPendingInvitationsForUser(String userId);
    List<SpaceInvitation> findInvitationsForSpace(String spaceId);
    boolean respondInvitation(String id, String inviteeId, String status, Instant respondedAt);
    void cancelPendingInvitations(String spaceId, Instant respondedAt);

    void insertTask(SharedTask task);
    Optional<SharedTask> findTask(String id);
    List<SharedTask> findTasksForSpace(String spaceId);
    boolean updateTask(String id, long expectedVersion, String title, String requirement,
                       Instant dueAt, ExecutionStatus overallStatus, Instant updatedAt);
    boolean updateTaskAssignment(String id, long version, ExecutionMode mode, ExecutionStatus status, Instant at);
    boolean updateTaskStatus(String id, long expectedVersion, ExecutionStatus status, Instant updatedAt);
    boolean deleteTask(String id, long expectedVersion);

    void setWorkload(String taskId,String userId,int workload);
    void insertExecutor(TaskExecutor executor);
    List<TaskExecutor> findExecutors(String taskId);
    Optional<TaskExecutor> findExecutor(String taskId, String userId);
    void archiveAndDeleteExecutor(String taskId, String userId, String archivedBy, Instant archivedAt);
    boolean updateExecutorStatus(String taskId, String userId, long expectedVersion,
                                 ExecutionStatus status, Instant startedAt, Instant completedAt, Integer progress, Integer resume);
    void cancelPendingTakeover(String spaceId);
    boolean setTransfer(String spaceId,long version,String target);
    boolean setArchive(String spaceId,long version,Instant archivedAt);
    boolean changeRole(String spaceId,String userId,SpaceRole expected,SpaceRole next);
    record Impact(String name, int memberCount, int taskCount, int unfinishedCount) {}
    Impact impact(String spaceId);

    boolean setDeputy(String space,String member,boolean deputy);
    List<TaskExecutor> spaceExecutors(String spaceId);
    void resumeExecutor(String taskId, String userId);
    boolean unchangedContent(String taskId,long expectedVersion);
    void insertComment(TaskComment comment);
    List<TaskComment> findComments(String taskId);
    void insertChange(TaskChangeRecord change);
    List<TaskChangeRecord> findChanges(String taskId);

    void insertNotification(Notification notification);
    List<Notification> findNotifications(String recipientId, boolean unread, String type, int limit, long offset);
    Optional<Notification> findNotification(String recipientId, String id);
    long countNotifications(String recipientId, boolean unread, String type);
    long countUnreadNotifications(String recipientId);
    void markAllRead(String recipientId, Instant at);
    boolean markNotificationRead(String id, String recipientId, Instant readAt);

    Optional<String> findIdempotentResult(String userId, String operation, String key);
    void insertIdempotentResult(String userId, String operation, String key, String resultId, Instant createdAt);
}
