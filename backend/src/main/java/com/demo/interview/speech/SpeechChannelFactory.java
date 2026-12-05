package com.demo.interview.speech;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.json.JsonCodec;
import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.speech.b1.AzureSpeechSdkFactory;
import com.demo.interview.speech.b1.PipelineSpeechChannel;
import com.demo.interview.speech.b2.AzureRealtimeWebSocketClient;
import com.demo.interview.speech.b2.RealtimeSpeechChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/**
 * SpeechChannelFactory 按请求/生效模式选择 B1 或 B2，并在 B2 不可用时同会话降级到 B1。
 */
@Component
public class SpeechChannelFactory {

    private static final Logger log = LoggerFactory.getLogger(SpeechChannelFactory.class);

    public static final String REASON_REQUESTED = "requested";
    public static final String REASON_SERVER_DEFAULT = "server_default";
    public static final String REASON_FALLBACK = "fallback";

    private final InterviewProperties properties;
    private final JsonCodec jsonCodec;
    private final AzureSpeechSdkFactory sdkFactory;
    private final Executor ttsExecutor;

    public SpeechChannelFactory(InterviewProperties properties,
                                JsonCodec jsonCodec,
                                AzureSpeechSdkFactory sdkFactory,
                                @Qualifier("ttsExecutor") Executor ttsExecutor) {
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.sdkFactory = sdkFactory;
        this.ttsExecutor = ttsExecutor;
    }

    /**
     * 打开一条语音通道。
     *
     * @param context  会话上下文
     * @param listener 通道监听器
     * @return 通道与最终生效模式
     */
    public SpeechChannelSession open(SessionSpeechContext context, SpeechChannelListener listener) {
        SpeechMode requested = context.requestedMode() == null ? defaultMode() : context.requestedMode();
        SpeechMode effective = context.effectiveMode() == null ? defaultMode() : context.effectiveMode();
        String reason = reasonFor(requested, effective);

        if (effective == SpeechMode.B2) {
            if (!properties.speech().b2Enabled()) {
                // B2 开关关闭：会话保持同一 session/slot/turn，降级到 B1。
                return openB1(context, listener, SpeechMode.B1, REASON_FALLBACK);
            }
            InterviewProperties.Azure.Realtime selected = realtimeFor(context.b2Profile());
            boolean glm = selected != null && AzureRealtimeWebSocketClient.isGlmEndpoint(selected.endpoint());
            RealtimeSpeechChannel realtime = null;
            try {
                realtime = new RealtimeSpeechChannel(properties, jsonCodec,
                        sdkFactory, properties.answer().silenceMs(), ttsExecutor, selected);
                realtime.setContext(context);
                realtime.open(listener);
                return new SpeechChannelSession(realtime, SpeechMode.B2, reason);
            } catch (RuntimeException ex) {
                if (realtime != null) {
                    closeQuietly(realtime);
                }
                if (glm || !sdkFactory.isConfigured()) {
                    // 智谱是独立方案，建连失败不改开 Azure Speech。没有 Speech 凭据时 Azure 主机同样不能降级。
                    log.warn("B2 channel open failed. sessionId={}, glm={}, error={}",
                            context.sessionId(), glm, ex.getMessage());
                    if (ex instanceof SpeechChannelException speechEx) {
                        throw speechEx;
                    }
                    throw new SpeechChannelException(new SpeechError(
                            SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                            ex.getMessage() == null ? "Failed to open B2 realtime channel" : ex.getMessage(),
                            true, true), ex);
                }
                // B2 failed: keep session/slot/turn/transcript and fall back to B1.
                // 记录原因，否则降级只在页面可见、日志里无从定位。
                log.warn("B2 channel open failed; falling back to B1. sessionId={}, error={}",
                        context.sessionId(), ex.getMessage());
                return openB1(context, listener, SpeechMode.B1, REASON_FALLBACK);
            }
        }
        return openB1(context, listener, effective, reason);
    }

    private InterviewProperties.Azure.Realtime realtimeFor(String profile) {
        InterviewProperties.Azure azure = properties.azure();
        if (azure == null) {
            return null;
        }
        if (ModelProfiles.REMOTE.equals(profile)) {
            return azure.realtimeRemote();
        }
        return azure.realtime();
    }

    private SpeechMode defaultMode() {
        SpeechMode mode = properties.speech().defaultMode();
        return mode == null ? SpeechMode.B1 : mode;
    }

    private void closeQuietly(SpeechChannel channel) {
        try {
            channel.close();
        } catch (RuntimeException ignored) {
            // best-effort cleanup
        }
    }

    private SpeechChannelSession openB1(SessionSpeechContext context,
                                        SpeechChannelListener listener,
                                        SpeechMode effective,
                                        String reason) {
        PipelineSpeechChannel channel = new PipelineSpeechChannel(
                sdkFactory, properties.answer().silenceMs(), ttsExecutor);
        try {
            channel.open(listener);
            return new SpeechChannelSession(channel, effective, reason);
        } catch (SpeechChannelException ex) {
            closeQuietly(channel);
            throw ex;
        } catch (RuntimeException ex) {
            closeQuietly(channel);
            throw new SpeechChannelException(new SpeechError(
                    SpeechError.SPEECH_CHANNEL_UNAVAILABLE,
                    "Speech channel unavailable: " + ex.getMessage(), true, false), ex);
        }
    }

    private String reasonFor(SpeechMode requested, SpeechMode effective) {
        if (requested == effective) {
            return REASON_REQUESTED;
        }
        if (requested == SpeechMode.B2 && effective == SpeechMode.B1
                && properties.speech().allowClientOverride()) {
            // 请求 B2 但只能提供 B1：开关关闭或建连失败，均按合同视为降级。
            return REASON_FALLBACK;
        }
        return REASON_SERVER_DEFAULT;
    }

    /**
     * SpeechChannelSession 通道与最终模式。
     *
     * @param channel       语音通道
     * @param effectiveMode 生效模式
     * @param reason        模式原因
     */
    public record SpeechChannelSession(SpeechChannel channel, SpeechMode effectiveMode, String reason) {
    }
}
