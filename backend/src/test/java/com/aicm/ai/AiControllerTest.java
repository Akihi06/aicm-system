package com.aicm.ai;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.ai.AiModels.SuggestionResult;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class AiControllerTest {
    @Mock AiWorkflowService service;

    @Test
    void imageSuggestionDelegatesSelectedTaskAndImageToWorkflow() throws Exception {
        AiController controller = new AiController(service, org.mockito.Mockito.mock(InferenceJobs.class));
        AccountPrincipal principal = new AccountPrincipal("u1", "akihi06", 0);
        MockMultipartFile image = new MockMultipartFile("image", "notice.png", "image/png", new byte[]{1, 2, 3});
        LocalDate sourceDate = LocalDate.of(2026, 12, 12);
        when(service.suggestUpdateImage("u1", "PRIVATE", "t1", image.getBytes(), "image/png", sourceDate))
                .thenReturn(new SuggestionResult("input-1", false, null, "没有明确变更", "AI-NO-CHANGE"));

        controller.suggestImage(principal, "PRIVATE", "t1", image, sourceDate);

        verify(service).suggestUpdateImage("u1", "PRIVATE", "t1", image.getBytes(), "image/png", sourceDate);
    }
}
