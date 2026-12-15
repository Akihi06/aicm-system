package com.aicm.task.application;

import java.time.Instant;
import org.springframework.http.HttpStatus;

public final class TaskDeadline {
    private TaskDeadline() {}

    public static void validate(Instant deadline, Instant now) {
        if (deadline != null && deadline.isBefore(now)) {
            throw new TaskException("TASK-DUE-IN-PAST", HttpStatus.BAD_REQUEST,
                    "截止时间已过，请改为将来的时间或清空截止时间。");
        }
    }
}
