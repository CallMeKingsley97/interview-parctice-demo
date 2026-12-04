package com.demo.interview.common.web;

import java.util.Map;

/**
 * 统一错误响应体：{@code {requestId, error:{code,message,retryable,details}}}。
 */
public record ApiErrorResponse(String requestId, ApiError error) {

    public record ApiError(String code, String message, boolean retryable, Map<String, Object> details) {
    }
}
