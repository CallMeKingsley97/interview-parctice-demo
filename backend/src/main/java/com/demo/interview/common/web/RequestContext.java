package com.demo.interview.common.web;

/**
 * 当前请求上下文：保存 {@code RequestIdFilter} 为本次请求生成的 requestId。
 *
 * <p>过滤器在 finally 中清理，避免线程复用时串号。</p>
 */
public final class RequestContext {

    private static final ThreadLocal<String> REQUEST_ID = new ThreadLocal<>();

    private RequestContext() {
    }

    public static void set(String requestId) {
        REQUEST_ID.set(requestId);
    }

    public static String get() {
        return REQUEST_ID.get();
    }

    public static void clear() {
        REQUEST_ID.remove();
    }
}
