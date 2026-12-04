package com.demo.interview.common.json;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Jackson 3 的轻量包装：统一忽略未知字段，序列化失败抛 {@link ErrorCode#INTERNAL_ERROR}。
 */
@Component
public class JsonCodec {

    private final JsonMapper mapper;

    public JsonCodec(JsonMapper jsonMapper) {
        this.mapper = jsonMapper.rebuild()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .build();
    }

    public String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to serialize JSON", e);
        }
    }

    public <T> T fromJson(String json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to deserialize JSON", e);
        }
    }

    public <T> T fromJson(byte[] json, Class<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "Failed to deserialize JSON", e);
        }
    }
}
