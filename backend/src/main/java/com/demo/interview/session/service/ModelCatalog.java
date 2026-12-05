package com.demo.interview.session.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.session.api.dto.SpeechOptionsResponse;
import org.springframework.stereotype.Component;

/**
 * ModelCatalog 判断文字模型和 B2 线路哪一端已经配齐。
 */
@Component
public class ModelCatalog {

    private final InterviewProperties properties;
    private final AgentClient agentClient;

    public ModelCatalog(InterviewProperties properties, AgentClient agentClient) {
        this.properties = properties;
        this.agentClient = agentClient;
    }

    /**
     * 文字模型两端是否可用。Agent 没有应答时，远端视为不可用。
     *
     * @return 可用性
     */
    public SpeechOptionsResponse.ProfileAvailability textModels() {
        AgentClient.TextModelAvailability availability = agentClient.textModels();
        return new SpeechOptionsResponse.ProfileAvailability(availability.local(), availability.remote());
    }

    /**
     * B2 线路两端是否可用。只看地址和密钥。
     *
     * @return 可用性
     */
    public SpeechOptionsResponse.ProfileAvailability b2Profiles() {
        InterviewProperties.Azure azure = properties.azure();
        InterviewProperties.Azure.Realtime local = azure == null ? null : azure.realtime();
        InterviewProperties.Azure.Realtime remote = azure == null ? null : azure.realtimeRemote();
        return new SpeechOptionsResponse.ProfileAvailability(
                ModelProfiles.configured(local), ModelProfiles.configured(remote));
    }

    /**
     * 解析文字模型。远端未配置时拒绝。
     *
     * @param requested 请求值，可空
     * @return local 或 remote
     */
    public String requireText(String requested) {
        String profile = ModelProfiles.parse(requested);
        if (ModelProfiles.REMOTE.equals(profile) && !textModels().remote()) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "Remote text model is not configured");
        }
        return profile;
    }

    /**
     * 解析 B2 线路。生效模式不是 B2 时只保存选择，不检查地址。
     *
     * @param requested 请求值，可空
     * @param effective 生效语音模式
     * @return local 或 remote
     */
    public String requireB2(String requested, SpeechMode effective) {
        String profile = ModelProfiles.parse(requested);
        if (effective != SpeechMode.B2) {
            return profile;
        }
        SpeechOptionsResponse.ProfileAvailability available = b2Profiles();
        boolean ready = ModelProfiles.REMOTE.equals(profile) ? available.remote() : available.local();
        if (!ready) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "B2 line is not configured");
        }
        return profile;
    }
}
