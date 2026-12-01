package com.aicm.ai;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiParseService parseService;
    private final AiConfirmService confirmService;

    public AiController(AiParseService parseService, AiConfirmService confirmService) {
        this.parseService = parseService;
        this.confirmService = confirmService;
    }

    @PostMapping("/parse")
    public AiParseResult parse(@Valid @RequestBody AiParseRequest request) {
        return parseService.safeParse(request.rawContent());
    }

    @PostMapping("/confirm")
    public Long confirm(@AuthenticationPrincipal Long userId,
                        @RequestBody AiDraft draft) {
        return confirmService.confirm(userId, draft);
    }
}
