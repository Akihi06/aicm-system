package com.aicm.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AiParseServiceTest {
    @Test void onlyTruncatedLocalImageCanBeRetriedOnce() {
        for (boolean local : new boolean[]{true,false}) {
            var jobs = mock(InferenceJobs.class);
            when(jobs.localOnly()).thenReturn(local);
            when(jobs.call(any(Prompt.class),eq(true))).thenReturn("{", "{\"drafts\":[]}");
            var result = new AiParseService(jobs,new ObjectMapper()).parseImage(
                    new byte[]{1,2},"image/png",LocalDate.of(2026,12,18));
            assertThat(result.code()).isEqualTo(local ? "AI-NO-RESULT" : "AI-UNAVAILABLE");
            verify(jobs,times(local ? 2 : 1)).call(any(Prompt.class),eq(true));
        }
    }
}
