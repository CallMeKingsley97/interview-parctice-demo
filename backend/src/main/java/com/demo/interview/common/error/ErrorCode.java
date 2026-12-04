package com.demo.interview.common.error;

/**
 * 合同 5.1 全量错误码的单一来源：错误码、HTTP 状态与默认是否可重试。
 */
public enum ErrorCode {
    INVALID_ARGUMENT(400, false),
    FILE_TOO_LARGE(400, false),
    UNSUPPORTED_FILE_TYPE(400, false),
    DOCUMENT_PARSE_FAILED(400, false),
    INVALID_JOB(400, false),
    TICKET_EXPIRED(401, true),
    SESSION_NOT_FOUND(404, false),
    PLAN_NOT_READY(409, false),
    PLAN_FAILED(409, true),
    SESSION_NOT_STARTABLE(409, false),
    SESSION_NOT_ACTIVE(409, false),
    REPORT_NOT_READY(409, true),
    REPORT_FAILED(409, true),
    SPEECH_CHANNEL_UNAVAILABLE(503, true),
    INTERNAL_ERROR(500, true);

    private final int httpStatus;
    private final boolean defaultRetryable;

    ErrorCode(int httpStatus, boolean defaultRetryable) {
        this.httpStatus = httpStatus;
        this.defaultRetryable = defaultRetryable;
    }

    /** 错误码名称，与枚举名一致。 */
    public String code() {
        return name();
    }

    /** 默认 HTTP 状态码。 */
    public int httpStatus() {
        return httpStatus;
    }

    /** 默认是否可重试。 */
    public boolean defaultRetryable() {
        return defaultRetryable;
    }
}
