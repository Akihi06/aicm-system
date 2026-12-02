package com.aicm.ai;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConfirmService {

    // 若已有事项 Service，注入它；这里用接口占位，替换为实际的事项写入服务
    private final ObjectProvider<TaskWritePort> taskWritePorts;

    public AiConfirmService(ObjectProvider<TaskWritePort> taskWritePorts) {
        this.taskWritePorts = taskWritePorts;
    }

    @Transactional
    public Long confirm(Long userId, AiDraft draft) {
        if (draft == null) {
            throw new IllegalArgumentException("草稿不能为空");
        }
        if (draft.title() == null || draft.title().isBlank()) {
            throw new IllegalArgumentException("标题不能为空");
        }
        // 服务端二次校验：日期不能早于当前时间（按业务规则可调）
        if (draft.dueDate() != null && draft.dueDate().isBefore(java.time.LocalDateTime.now())) {
            throw new IllegalArgumentException("截止时间不能早于当前时间");
        }
        TaskWritePort taskWritePort = taskWritePorts.getIfAvailable();
        if (taskWritePort == null) {
            throw new IllegalStateException("事项写入服务尚未接入");
        }
        return taskWritePort.createFromDraft(userId, draft);
    }
}
