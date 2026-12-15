package com.aicm.ai;

import com.aicm.task.application.TaskException;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InferenceJobsTest {
    private final InferenceJobs jobs = new InferenceJobs(null, null);

    @AfterEach void cleanup() { jobs.close(); }

    @Test void timeoutDiscardsLateResult() {
        var latch = new CountDownLatch(1);
        var failure = assertThrows(TaskException.class, () -> jobs.await("a", UUID.randomUUID(),
                () -> { latch.await(); return null; }, 20));
        assertEquals("AI-TIMEOUT", failure.code());
    }

    @Test void cancellationScopedToOwner() throws Exception {
        var id = UUID.randomUUID();
        var started = new CountDownLatch(1);
        var running = CompletableFuture.supplyAsync(() -> jobs.await("a", id, () -> {
            started.countDown();
            new CountDownLatch(1).await();
            return null;
        }, 5000));
        assertTrue(started.await(2, TimeUnit.SECONDS));
        assertFalse(jobs.cancel("other", id));
        assertTrue(jobs.cancel("a", id));
        var error = assertThrows(ExecutionException.class, () -> running.get(2, TimeUnit.SECONDS));
        assertEquals("AI-CANCELLED", ((TaskException) error.getCause()).code());
        assertFalse(jobs.cancel("a", id));
    }
}
