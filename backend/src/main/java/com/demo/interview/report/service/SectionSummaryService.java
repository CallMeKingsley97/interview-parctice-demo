package com.demo.interview.report.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.event.SlotCompletedEvent;
import com.demo.interview.conversation.domain.TranscriptSegment;
import com.demo.interview.conversation.service.TranscriptService;
import com.demo.interview.plan.domain.PlanSlotView;
import com.demo.interview.plan.service.PlanQueryService;
import com.demo.interview.report.domain.SectionSummaryEntity;
import com.demo.interview.report.repository.SectionSummaryMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * SectionSummaryService 按槽生成回答小节，一槽一条；失败不阻塞对话。
 */
@Service
public class SectionSummaryService {

    private static final Logger log = LoggerFactory.getLogger(SectionSummaryService.class);
    private static final int FALLBACK_MAX_CHARS = 600;

    private final SectionSummaryMapper sectionSummaryMapper;
    private final TranscriptService transcriptService;
    private final PlanQueryService planQueryService;
    private final AgentClient agentClient;
    private final SessionMapper sessionMapper;
    private final Executor reportExecutor;

    public SectionSummaryService(SectionSummaryMapper sectionSummaryMapper,
                                 TranscriptService transcriptService,
                                 PlanQueryService planQueryService,
                                 AgentClient agentClient,
                                 SessionMapper sessionMapper,
                                 @Qualifier("reportExecutor") Executor reportExecutor) {
        this.sectionSummaryMapper = sectionSummaryMapper;
        this.transcriptService = transcriptService;
        this.planQueryService = planQueryService;
        this.agentClient = agentClient;
        this.sessionMapper = sessionMapper;
        this.reportExecutor = reportExecutor;
    }

    /**
     * 槽完成事件：异步生成该槽小节。
     *
     * @param event 槽完成事件
     */
    @EventListener
    public void onSlotCompleted(SlotCompletedEvent event) {
        try {
            reportExecutor.execute(() -> generate(event.sessionId(), event.slotNo()));
        } catch (RejectedExecutionException ex) {
            log.warn("Section summary queue rejected, sessionId={}, slotNo={}",
                    event.sessionId(), event.slotNo());
        }
    }

    /**
     * 生成单槽小节，已存在或该槽无 ANSWER 时跳过。
     *
     * @param sessionId 会话 ID
     * @param slotNo    槽号
     */
    public void generate(String sessionId, int slotNo) {
        if (sectionSummaryMapper.findBySlot(sessionId, slotNo) != null) {
            return;
        }
        List<TranscriptSegment> answers = transcriptService.listAnswersForSlot(sessionId, slotNo);
        if (answers.isEmpty()) {
            return;
        }
        String answerText = joinAnswers(answers);
        String question = findQuestion(sessionId, slotNo);
        String text;
        try {
            AgentDtos.SectionResponse response = agentClient.sectionSummary(
                    new AgentDtos.SectionRequest(slotNo, question, answerText), textModel(sessionId));
            text = response == null || response.text() == null || response.text().isBlank()
                    ? fallback(answers) : response.text().trim();
        } catch (RuntimeException ex) {
            log.warn("Section summary failed, using fallback. sessionId={}, slotNo={}", sessionId, slotNo, ex);
            text = fallback(answers);
        }
        persist(sessionId, slotNo, text);
    }

    /**
     * 报告生成前兜底补齐缺失小节。
     *
     * @param sessionId 会话 ID
     */
    public void ensureAll(String sessionId) {
        Map<Integer, Boolean> answeredSlots = new LinkedHashMap<>();
        for (TranscriptSegment segment : transcriptService.listAnswers(sessionId)) {
            if (segment.getSlotNo() != null) {
                answeredSlots.put(segment.getSlotNo(), Boolean.TRUE);
            }
        }
        for (Integer slotNo : answeredSlots.keySet()) {
            generate(sessionId, slotNo);
        }
    }

    /**
     * 列出本场小节，按 slot 升序。
     *
     * @param sessionId 会话 ID
     * @return 小节列表
     */
    public List<SectionSummaryEntity> list(String sessionId) {
        return sectionSummaryMapper.listBySession(sessionId);
    }

    private void persist(String sessionId, int slotNo, String text) {
        OffsetDateTime now = OffsetDateTime.now();
        SectionSummaryEntity entity = new SectionSummaryEntity();
        entity.setSessionId(sessionId);
        entity.setSlotNo(slotNo);
        entity.setText(text);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            sectionSummaryMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            log.debug("Section summary already exists, sessionId={}, slotNo={}", sessionId, slotNo);
        }
    }

    private String findQuestion(String sessionId, int slotNo) {
        for (PlanSlotView slot : planQueryService.listSlots(sessionId)) {
            if (slot.slotNo() == slotNo) {
                return slot.question();
            }
        }
        return "";
    }

    private static String joinAnswers(List<TranscriptSegment> answers) {
        StringBuilder builder = new StringBuilder();
        for (TranscriptSegment answer : answers) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(answer.getText());
        }
        return builder.toString();
    }

    private static String fallback(List<TranscriptSegment> answers) {
        String joined = joinAnswers(answers).trim();
        return joined.length() <= FALLBACK_MAX_CHARS
                ? joined : joined.substring(0, FALLBACK_MAX_CHARS);
    }

    private String textModel(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        return ModelProfiles.textModel(session == null ? null : session.getConfigSnapshot());
    }

    /**
     * 供汇总使用的槽小节条目。
     *
     * @param sessionId 会话 ID
     * @return 条目列表
     */
    public List<AgentDtos.SectionItem> toItems(String sessionId) {
        List<AgentDtos.SectionItem> items = new ArrayList<>();
        for (SectionSummaryEntity entity : list(sessionId)) {
            items.add(new AgentDtos.SectionItem(entity.getSlotNo(), entity.getText()));
        }
        return items;
    }
}
