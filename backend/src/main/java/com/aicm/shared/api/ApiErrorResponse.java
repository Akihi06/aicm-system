package com.aicm.shared.api;

import java.util.List;
import java.util.Map;

public record ApiErrorResponse(
        String code,
        String message,
        String traceId,
        List<Map<String, String>> fieldErrors
) {
}

