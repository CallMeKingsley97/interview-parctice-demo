package com.demo.interview.speech;

import com.demo.interview.common.type.SpeechMode;
import com.demo.interview.plan.domain.PlanSlotView;

/**
 * SessionSpeechContext 打开语音通道所需的会话上下文。
 *
 * @param sessionId     会话 ID
 * @param requestedMode 请求模式
 * @param effectiveMode 当前生效模式
 * @param language      语言
 * @param planBrief     计划简述
 * @param roleSummary   职位摘要
 * @param currentSlot   当前主问题槽
 */
public record SessionSpeechContext(
        String sessionId,
        SpeechMode requestedMode,
        SpeechMode effectiveMode,
        String language,
        String planBrief,
        String roleSummary,
        PlanSlotView currentSlot) {
}
