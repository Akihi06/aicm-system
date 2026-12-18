package com.aicm.task.domain;

import java.time.Instant;

public record PrivateTask(
        String id,
        String ownerId,
        String title,
        String requirement,
        Instant dueAt,
        int progressPercent,
        ExecutionStatus status,
        TaskSource source,
        long version,
        Instant createdAt,
        Instant updatedAt, String progressMode, long lastEditVersion, java.time.LocalDate dueDate
) {
    public PrivateTask(String id,String owner,String title,String requirement,Instant dueAt,int percent,
                       ExecutionStatus status,TaskSource source,long version,Instant createdAt,Instant updatedAt){
        this(id,owner,title,requirement,dueAt,percent,status,source,version,createdAt,updatedAt,"MANUAL",version,null);
    }
}
