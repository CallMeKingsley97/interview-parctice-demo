package com.demo.interview.session.service;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;

/**
 * 本场面试时长。不传时用配置里的默认毫秒；传入时接受 1 到 60 的整数分钟。
 */
public final class SessionDuration {

    public static final int MIN_MINUTES = 1;
    public static final int MAX_MINUTES = 60;

    private static final long MILLIS_PER_MINUTE = 60_000L;

    private SessionDuration() {
    }

    /**
     * @param durationMinutes 请求里的分钟数，可空
     * @param defaultMillis   配置缺省毫秒
     * @return 本场毫秒
     */
    public static long resolveMillis(Integer durationMinutes, long defaultMillis) {
        if (durationMinutes == null) {
            return defaultMillis;
        }
        if (durationMinutes < MIN_MINUTES || durationMinutes > MAX_MINUTES) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT,
                    "durationMinutes must be a whole number from " + MIN_MINUTES + " to " + MAX_MINUTES);
        }
        return durationMinutes.longValue() * MILLIS_PER_MINUTE;
    }
}
