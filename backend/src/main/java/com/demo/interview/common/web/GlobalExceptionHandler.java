package com.demo.interview.common.web;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一错误体：错误码来自 {@link ErrorCode}，requestId 与 {@link RequestIdFilter} 写入的响应头一致。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiErrorResponse> handleApiException(ApiException exception) {
        return build(exception.errorCode(), exception.getMessage(), exception.isRetryable(),
                exception.details(), exception.httpStatus());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception) {
        Map<String, Object> details = new LinkedHashMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            details.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        return build(ErrorCode.INVALID_ARGUMENT, "Request validation failed", false, details,
                ErrorCode.INVALID_ARGUMENT.httpStatus());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException exception) {
        return build(ErrorCode.FILE_TOO_LARGE, "Uploaded file exceeds the maximum allowed size",
                false, Map.of(), ErrorCode.FILE_TOO_LARGE.httpStatus());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableMessage(
            HttpMessageNotReadableException exception) {
        return build(ErrorCode.INVALID_ARGUMENT, "Malformed request body", false, Map.of(),
                ErrorCode.INVALID_ARGUMENT.httpStatus());
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingPart(MissingServletRequestPartException exception) {
        return build(ErrorCode.INVALID_ARGUMENT, "Required request part is missing", false,
                Map.of("part", exception.getRequestPartName()), ErrorCode.INVALID_ARGUMENT.httpStatus());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException exception) {
        return build(ErrorCode.INVALID_ARGUMENT, "Required request parameter is missing", false,
                Map.of("parameter", exception.getParameterName()), ErrorCode.INVALID_ARGUMENT.httpStatus());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception) {
        return build(ErrorCode.INVALID_ARGUMENT, "Request parameter has an invalid type", false,
                Map.of("parameter", exception.getName()), ErrorCode.INVALID_ARGUMENT.httpStatus());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception) {
        log.error("Unhandled request exception, requestId={}", RequestContext.get(), exception);
        return build(ErrorCode.INTERNAL_ERROR, "Internal server error", true, Map.of(),
                ErrorCode.INTERNAL_ERROR.httpStatus());
    }

    private ResponseEntity<ApiErrorResponse> build(ErrorCode errorCode, String message,
                                                   boolean retryable, Map<String, Object> details,
                                                   int httpStatus) {
        ApiErrorResponse.ApiError error = new ApiErrorResponse.ApiError(
                errorCode.code(), message, retryable, details == null ? Map.of() : details);
        ApiErrorResponse body = new ApiErrorResponse(RequestContext.get(), error);
        return ResponseEntity.status(httpStatus).body(body);
    }
}
