// backend/src/main/java/com/aicm/ai/TaskWritePort.java
package com.aicm.ai;

public interface TaskWritePort {
    Long createFromDraft(Long userId, AiDraft draft);
}
