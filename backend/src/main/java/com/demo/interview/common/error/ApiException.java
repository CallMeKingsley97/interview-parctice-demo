package com.demo.interview.common.error;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务异常：携带合同错误码、可选 details、可覆盖的 HTTP 状态与可重试语义。
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final transient Map<String, Object> details;
    private final int httpStatus;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.code(), Map.of());
    }

    public ApiException(ErrorCode errorCode, String message) {
        this(errorCode, message, Map.of());
    }

    public ApiException(ErrorCode errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(details));
        this.httpStatus = errorCode.httpStatus();
    }

    public ApiException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.details = Map.of();
        this.httpStatus = errorCode.httpStatus();
    }

    /** 允许调用方覆盖 HTTP 状态（例如容量不足时 INTERNAL_ERROR 返回 503）。 */
    public ApiException(ErrorCode errorCode, String message, int httpStatus) {
        super(message);
        this.errorCode = errorCode;
        this.details = Map.of();
        this.httpStatus = httpStatus;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public Map<String, Object> details() {
        return details;
    }

    public boolean isRetryable() {
        return errorCode.defaultRetryable();
    }

    public int httpStatus() {
        return httpStatus;
    }
}
