package com.aicm.space.application;

import org.springframework.http.HttpStatus;

public class CollaborationException extends RuntimeException {
    private final String code;
    private final HttpStatus status;

    public CollaborationException(String code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public String code() { return code; }
    public HttpStatus status() { return status; }
}
