
package com.aicm.ai;

import java.time.LocalDateTime;

public record AiDraft(
        String title,
        LocalDateTime dueDate,
        String requirement
) {
}
