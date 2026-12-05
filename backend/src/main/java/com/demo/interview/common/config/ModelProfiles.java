package com.demo.interview.common.config;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Locale;

/**
 * 一场面试的文字模型和 B2 线路。只取 local 或 remote，密钥不进这个值。
 */
public final class ModelProfiles {

    public static final String LOCAL = "local";
    public static final String REMOTE = "remote";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ModelProfiles() {
    }

    /**
     * 解析页面提交的选择。空值是 local。
     *
     * @param requested 请求值，可空
     * @return local 或 remote
     */
    public static String parse(String requested) {
        if (requested == null || requested.isBlank()) {
            return LOCAL;
        }
        String value = requested.trim().toLowerCase(Locale.ROOT);
        if (LOCAL.equals(value) || REMOTE.equals(value)) {
            return value;
        }
        throw new ApiException(ErrorCode.INVALID_ARGUMENT, "Unsupported model profile: " + requested);
    }

    /**
     * 从 config_snapshot 读取文字模型。缺失或损坏时是 local。
     *
     * @param snapshot 会话上的 JSON
     * @return local 或 remote
     */
    public static String textModel(String snapshot) {
        return read(snapshot, "textModel");
    }

    /**
     * 从 config_snapshot 读取 B2 线路。缺失或损坏时是 local。
     *
     * @param snapshot 会话上的 JSON
     * @return local 或 remote
     */
    public static String b2Profile(String snapshot) {
        return read(snapshot, "b2Profile");
    }

    /**
     * 地址和密钥都有才算这条线路可用。部署名可以为空。
     *
     * @param realtime Realtime 配置，可空
     * @return 配齐时返回 true
     */
    public static boolean configured(InterviewProperties.Azure.Realtime realtime) {
        return realtime != null && notBlank(realtime.endpoint()) && notBlank(realtime.apiKey());
    }

    private static String read(String snapshot, String key) {
        if (snapshot == null || snapshot.isBlank()) {
            return LOCAL;
        }
        try {
            JsonNode value = JSON.readTree(snapshot).get(key);
            if (value == null || value.isNull() || value.asText().isBlank()) {
                return LOCAL;
            }
            return parse(value.asText());
        } catch (ApiException ex) {
            return LOCAL;
        } catch (RuntimeException ex) {
            return LOCAL;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
