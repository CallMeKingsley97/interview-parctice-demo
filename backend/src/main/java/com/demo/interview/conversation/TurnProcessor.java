package com.demo.interview.conversation;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.event.SlotCompletedEvent;
import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.realtime.event.EventPayloads;
import com.demo.interview.realtime.event.ServerEvent;
import com.demo.interview.realtime.event.SessionEventHub;
import com.demo.interview.realtime.session.SessionRuntime;
import com.demo.interview.realtime.session.SessionRuntimeRegistry;
import com.demo.interview.conversation.service.TranscriptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * TurnProcessor 合同 4.3 的定稿回合处理：落库、分类、澄清、追问与切槽。
 *
 * <p>所有方法都在会话串行执行器线程内调用；Agent 失败只发非致命 ERROR，
 * 不推进 slot、不改变追问计数。同一 turnId 重放返回已记录结果。</p>
 */
@Component
public class TurnProcessor {

    private static final Logger log = LoggerFactory.getLogger(TurnProcessor.class);

    private static final String ERROR_CODE = "INTERNAL_ERROR";
    private static final String REPEAT_EN = "Please say that once more.";
    private static final String REPEAT_ZH = "请再说一遍。";

    private final AgentClient agentClient;
    private final ClassificationPolicy classificationPolicy;
    private final TurnRegistry turnRegistry;
    private final TranscriptService transcriptService;
    private final SessionRuntimeRegistry runtimeRegistry;
    private final SessionEventHub eventHub;
    private final PlanService planService;
    private final ApplicationEventPublisher eventPublisher;

    public TurnProcessor(AgentClient agentClient,
                         ClassificationPolicy classificationPolicy,
                         TurnRegistry turnRegistry,
                         TranscriptService transcriptService,
                         SessionRuntimeRegistry runtimeRegistry,
                         SessionEventHub eventHub,
                         PlanService planService,
                         ApplicationEventPublisher eventPublisher) {
        this.agentClient = agentClient;
        this.classificationPolicy = classificationPolicy;
        this.turnRegistry = turnRegistry;
        this.transcriptService = transcriptService;
        this.runtimeRegistry = runtimeRegistry;
        this.eventHub = eventHub;
        this.planService = planService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 处理一条定稿转写。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @param roundNo   回合号
     * @param text      定稿文本
     * @param source    转写来源
     * @return 后续动作
     */
    public TurnRegistry.TurnOutcome processFinal(String sessionId, String turnId, int roundNo,
                                                 String text, TranscriptSource source) {
        TurnRegistry.TurnOutcome completed = turnRegistry.completed(sessionId, turnId);
        if (completed != null) {
            return completed;
        }
        if (!turnRegistry.begin(sessionId, turnId)) {
            TurnRegistry.TurnOutcome racing = turnRegistry.completed(sessionId, turnId);
            return racing == null ? TurnRegistry.TurnOutcome.ignored() : racing;
        }
        TurnRegistry.TurnOutcome outcome;
        try {
            outcome = doProcess(sessionId, turnId, roundNo, text, source);
        } catch (RuntimeException ex) {
            log.error("Turn processing failed. sessionId={}, turnId={}", sessionId, turnId, ex);
            publishError(sessionId, "Turn processing failed");
            outcome = TurnRegistry.TurnOutcome.error();
        }
        turnRegistry.complete(sessionId, turnId, outcome);
        return outcome;
    }

    private TurnRegistry.TurnOutcome doProcess(String sessionId, String turnId, int roundNo,
                                               String text, TranscriptSource source) {
        SessionRuntime runtime = runtimeRegistry.get(sessionId);
        if (runtime == null || !runtime.isStarted() || runtime.isClosingStarted()) {
            return TurnRegistry.TurnOutcome.ignored();
        }
        PlanSlotView slot = runtime.getCurrentSlot();
        if (slot == null || text == null || text.isBlank()) {
            return TurnRegistry.TurnOutcome.ignored();
        }
        int followUpCount = runtime.getFollowUpCount();
        String openGap = runtime.getOpenGap();
        String question = runtime.getCurrentQuestionText();

        long seq = transcriptService.appendFinal(sessionId, turnId, roundNo, slot.slotNo(), text, source);

        AgentDtos.ClassifyResponse response;
        try {
            response = agentClient.classify(new AgentDtos.ClassifyRequest(
                    question, text, roundNo, followUpCount, openGap), runtime.getTextModel());
        } catch (RuntimeException ex) {
            log.warn("Classify agent failed. sessionId={}, turnId={}", sessionId, turnId, ex);
            publishError(sessionId, "Classification failed");
            return TurnRegistry.TurnOutcome.repeat(REPEAT_EN, REPEAT_ZH);
        }

        ClassificationPolicy.Decision decision = classificationPolicy.decide(
                response.classification(), response.followDecision(), response.gap(), response.quote(),
                text, followUpCount, openGap);

        if (decision.action() == ClassificationPolicy.Action.CLARIFICATION) {
            transcriptService.updateClassification(sessionId, seq, TranscriptClassification.CLARIFICATION);
            try {
                AgentDtos.TextResponse clarified = agentClient.clarify(
                        new AgentDtos.ClarifyRequest(question, text), runtime.getTextModel());
                String prompt = requireText(clarified.text());
                return TurnRegistry.TurnOutcome.clarification(prompt, displayZh(clarified.textZh()), slot.slotNo(),
                        runtime.getTotalSlots(), slot.questionType().name(), followUpCount);
            } catch (RuntimeException ex) {
                log.warn("Clarify agent failed. sessionId={}, turnId={}", sessionId, turnId, ex);
                publishError(sessionId, "Clarification failed");
                return TurnRegistry.TurnOutcome.error();
            }
        }

        transcriptService.updateClassification(sessionId, seq, TranscriptClassification.ANSWER);
        runtime.markSlotAnswered();

        if (decision.action() == ClassificationPolicy.Action.COMPLETE_SLOT) {
            return completeSlot(sessionId, runtime, slot);
        }
        return followUp(sessionId, runtime, slot, question, text, decision, followUpCount);
    }

    private TurnRegistry.TurnOutcome followUp(String sessionId, SessionRuntime runtime, PlanSlotView slot,
                                              String question, String text,
                                              ClassificationPolicy.Decision decision, int followUpCount) {
        String prompt;
        String referenceZh;
        try {
            AgentDtos.TextResponse followed = agentClient.followUp(new AgentDtos.FollowUpRequest(
                    question, text, decision.quote(), decision.gap(), followUpCount), runtime.getTextModel());
            prompt = requireText(followed.text());
            referenceZh = displayZh(followed.textZh());
        } catch (RuntimeException ex) {
            log.warn("Follow-up agent failed. sessionId={}, slotNo={}", sessionId, slot.slotNo(), ex);
            publishError(sessionId, "Follow-up generation failed");
            return TurnRegistry.TurnOutcome.error();
        }
        boolean incremented = planService.incrementFollowUpCount(sessionId, slot.slotNo(),
                followUpCount, decision.gap());
        if (!incremented) {
            log.warn("Follow-up CAS failed, slot not advanced. sessionId={}, slotNo={}, expectedCount={}",
                    sessionId, slot.slotNo(), followUpCount);
            publishError(sessionId, "Follow-up state changed");
            return TurnRegistry.TurnOutcome.error();
        }
        FollowGap gap = decision.gap();
        runtime.incrementFollowUpCount(gap);
        return TurnRegistry.TurnOutcome.followUp(prompt, referenceZh, slot.slotNo(), runtime.getTotalSlots(),
                slot.questionType().name(), runtime.getFollowUpCount(), gap);
    }

    private TurnRegistry.TurnOutcome completeSlot(String sessionId, SessionRuntime runtime, PlanSlotView slot) {
        boolean completed = planService.completeSlot(sessionId, slot.slotNo());
        if (!completed) {
            log.warn("Slot completion CAS returned false. sessionId={}, slotNo={}", sessionId, slot.slotNo());
        }
        if (completed && runtime.isSlotAnswered()) {
            eventPublisher.publishEvent(new SlotCompletedEvent(sessionId, slot.slotNo(), runtime.getTotalSlots()));
        }
        runtime.resetSlotAnswered();

        List<PlanSlotView> slots = runtime.getSlots();
        int nextIndex = runtime.getCurrentSlotIndex() + 1;
        if (nextIndex < slots.size()) {
            PlanSlotView next = slots.get(nextIndex);
            runtime.setCurrentSlotIndex(nextIndex);
            runtime.setFollowUpCount(next.followUpCount());
            runtime.setOpenGap(next.openGap());
            runtime.setCurrentQuestionText(next.question());
            runtime.resetSlotAnswered();
            return TurnRegistry.TurnOutcome.nextQuestion(next.question(), displayZh(next.questionZh()), next.slotNo(),
                    runtime.getTotalSlots(), next.questionType().name());
        }
        return TurnRegistry.TurnOutcome.ending(slot.slotNo(), runtime.getTotalSlots(),
                slot.questionType().name());
    }

    private void publishError(String sessionId, String message) {
        eventHub.publish(sessionId, ServerEvent.of(ServerEvent.TYPE_ERROR, sessionId, null, null,
                new EventPayloads.Error(ERROR_CODE, message, false, true)));
    }

    private static String displayZh(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String requireText(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalStateException("Agent returned empty text");
        }
        return text;
    }
}
