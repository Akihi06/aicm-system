package com.aicm.task.domain;

import java.time.Instant;

public record TaskExecutor(String taskId, String userId, String username, ExecutionStatus status,
                           Instant startedAt, Instant completedAt, long version,
                           Integer progressPercent, @com.fasterxml.jackson.annotation.JsonIgnore Integer resumePercent, boolean suspended, int workload, String progressMode) {
    public TaskExecutor(String taskId,String userId,String username,ExecutionStatus status,Instant startedAt,
                        Instant completedAt,long version,Integer progressPercent,Integer resumePercent,boolean suspended,int workload) {
        this(taskId,userId,username,status,startedAt,completedAt,version,progressPercent,resumePercent,suspended,workload,"MANUAL");
    }
    public TaskExecutor(String taskId,String userId,String username,ExecutionStatus status,Instant startedAt,
                        Instant completedAt,long version,Integer progressPercent,Integer resumePercent,boolean suspended) {
        this(taskId,userId,username,status,startedAt,completedAt,version,progressPercent,resumePercent,suspended,1);
    }
    public TaskExecutor(String taskId,String userId,String username,ExecutionStatus status,Instant startedAt,
                        Instant completedAt,long version,Integer progressPercent,Integer resumePercent) {
        this(taskId,userId,username,status,startedAt,completedAt,version,progressPercent,resumePercent,false);
    }
    public TaskExecutor(String taskId, String userId, String username, ExecutionStatus status,
                        Instant startedAt, Instant completedAt, long version) {
        this(taskId,userId,username,status,startedAt,completedAt,version,null,0);
    }
    public TaskExecutor {
        if (status == ExecutionStatus.COMPLETED) progressPercent = 100;
        if (status == ExecutionStatus.NOT_STARTED) progressPercent = 0;
    }
}
