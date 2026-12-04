package com.aicm.shared.api;

import com.aicm.account.application.AccountConflictException;
import com.aicm.account.application.AuthenticationFailedException;
import com.aicm.account.application.AuthenticationRateLimitException;
import com.aicm.account.application.CredentialUpdateConflictException;
import com.aicm.account.application.CredentialVerificationException;
import com.aicm.account.application.PasswordPolicyException;
import com.aicm.account.application.RecoveryFailedException;
import com.aicm.shared.trace.TraceContext;
import com.aicm.space.application.CollaborationException;
import com.aicm.task.application.TaskException;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
        List<Map<String, String>> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message", error.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(
                new ApiErrorResponse("VAL-400", "请求字段校验失败", TraceContext.current(), errors)
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException exception) {
        return ResponseEntity.badRequest().body(
                new ApiErrorResponse("VAL-400", "请求参数不合法", TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingRequestHeaderException.class})
    ResponseEntity<ApiErrorResponse> handleRequestParameter(Exception exception) {
        return ResponseEntity.badRequest().body(
                new ApiErrorResponse("VAL-400", "请求参数格式不正确", TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(PasswordPolicyException.class)
    ResponseEntity<ApiErrorResponse> handlePasswordPolicy(PasswordPolicyException exception) {
        return ResponseEntity.badRequest().body(
                new ApiErrorResponse("VAL-400", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(AccountConflictException.class)
    ResponseEntity<ApiErrorResponse> handleAccountConflict(AccountConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(
                new ApiErrorResponse("ACC-409", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    ResponseEntity<ApiErrorResponse> handleAuthenticationFailed(AuthenticationFailedException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                new ApiErrorResponse("AUTH-401", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(AuthenticationRateLimitException.class)
    ResponseEntity<ApiErrorResponse> handleRateLimit(AuthenticationRateLimitException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(
                new ApiErrorResponse("AUTH-429", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler({CredentialVerificationException.class, RecoveryFailedException.class})
    ResponseEntity<ApiErrorResponse> handleCredentialVerification(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                new ApiErrorResponse("AUTH-401", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(CredentialUpdateConflictException.class)
    ResponseEntity<ApiErrorResponse> handleCredentialConflict(CredentialUpdateConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(
                new ApiErrorResponse("ACC-409", exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(CollaborationException.class)
    ResponseEntity<ApiErrorResponse> handleCollaboration(CollaborationException exception) {
        return ResponseEntity.status(exception.status()).body(
                new ApiErrorResponse(exception.code(), exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(TaskException.class)
    ResponseEntity<ApiErrorResponse> handleTask(TaskException exception) {
        return ResponseEntity.status(exception.status()).body(
                new ApiErrorResponse(exception.code(), exception.getMessage(), TraceContext.current(), List.of())
        );
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception) {
        log.error("Unhandled request failure", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                new ApiErrorResponse("SYS-500", "系统暂时无法处理请求", TraceContext.current(), List.of())
        );
    }
}

