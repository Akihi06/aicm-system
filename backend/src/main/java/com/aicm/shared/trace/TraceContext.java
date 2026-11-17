package com.aicm.shared.trace;

import org.slf4j.MDC;

public final class TraceContext {

    public static final String TRACE_ID = "traceId";

    private TraceContext() {
    }

    public static String current() {
        String traceId = MDC.get(TRACE_ID);
        return traceId == null ? "unavailable" : traceId;
    }
}

