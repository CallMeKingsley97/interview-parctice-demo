package com.demo.interview.conversation;

import com.demo.interview.common.event.PlanStatusChangedEvent;
import com.demo.interview.common.event.SessionEndingEvent;
import com.demo.interview.common.event.SessionStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * ConversationEventListener 将领域事件桥接到对话编排器。
 *
 * <p>只处理开场、结束与计划状态事件；reportOnly 的结束事件用于报告重试，
 * 不重复播放 closing。</p>
 */
@Component
public class ConversationEventListener {

    private final ConversationOrchestrator orchestrator;

    public ConversationEventListener(ConversationOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    /**
     * 会话开始：触发开场与第一题。
     *
     * @param event 会话开始事件
     */
    @EventListener
    public void onSessionStarted(SessionStartedEvent event) {
        orchestrator.onSessionStarted(event.sessionId());
    }

    /**
     * 会话进入结束：播放 closing 并触发报告；reportOnly 时忽略。
     *
     * @param event 会话结束事件
     */
    @EventListener
    public void onSessionEnding(SessionEndingEvent event) {
        if (event.reportOnly()) {
            return;
        }
        orchestrator.onSessionEnding(event.sessionId());
    }

    /**
     * 计划状态变化：转发 PLAN_STATUS 帧。
     *
     * @param event 计划状态事件
     */
    @EventListener
    public void onPlanStatusChanged(PlanStatusChangedEvent event) {
        orchestrator.onPlanStatusChanged(event.sessionId(), event.status(), event.message());
    }
}
