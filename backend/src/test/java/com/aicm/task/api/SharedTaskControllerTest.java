package com.aicm.task.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aicm.space.application.CollaborationException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SharedTaskControllerTest {
    @Test
    void treatsDateOnlyDeadlineAsEndOfDayInShanghai() {
        assertThat(SharedTaskController.parseDueAt("2026-12-02"))
                .isEqualTo(Instant.parse("2026-12-02T15:59:59.999999999Z"));
    }

    @Test
    void acceptsOffsetDateTimeAndRejectsAmbiguousLocalDateTime() {
        assertThat(SharedTaskController.parseDueAt("2026-12-02T18:30:00+08:00"))
                .isEqualTo(Instant.parse("2026-12-02T10:30:00Z"));
        assertThatThrownBy(() -> SharedTaskController.parseDueAt("2026-12-02T18:30:00"))
                .isInstanceOf(CollaborationException.class)
                .hasMessageContaining("带时区");
    }
}
