package com.aicm.ai;

public record AiParseResult(
        boolean success,
        AiDraft draft,
        String message
) {
    public static AiParseResult success(AiDraft draft) {
        return new AiParseResult(true, draft, null);
    }

    public static AiParseResult fallback(String message) {
        return new AiParseResult(false, null, message);
    }
}
