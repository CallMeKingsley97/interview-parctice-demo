package com.demo.interview.agent;

import com.demo.interview.common.type.FollowDecision;
import com.demo.interview.common.type.FollowGap;
import com.demo.interview.common.type.QuestionType;
import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.plan.domain.PlanSnapshot;

import java.util.List;

/**
 * AgentDtos 合同第 7 节全部 Agent 请求/响应 DTO。
 */
public final class AgentDtos {

    private AgentDtos() {
    }

    /** 写计划请求：后端固定 slot，模型只填 question / profileHook。rewrites 只列出要重写的槽。 */
    public record PlanRequest(String jobTitle, String company, String jdText, String resumeText,
                              String language, List<SlotInput> slots, List<SlotRewrite> rewrites) {

        public PlanRequest(String jobTitle, String company, String jdText, String resumeText,
                           String language, List<SlotInput> slots) {
            this(jobTitle, company, jdText, resumeText, language, slots, List.of());
        }
    }

    /** 固定槽输入。 */
    public record SlotInput(int slotNo, QuestionType type, String focus, String competency) {
    }

    /** 上一轮没通过的槽。下一轮只重写这些槽。 */
    public record SlotRewrite(int slotNo, String reason, String previousQuestion) {
    }

    /** 写计划响应。 */
    public record PlanResponse(String seniority, String candidateBrief, String roleSummary,
                               FitSummary fitSummary, List<SlotOutput> slots) {
    }

    /** 匹配摘要。 */
    public record FitSummary(List<String> strengths, List<String> gaps) {
    }

    /**
     * 模型填充的槽内容。
     *
     * @param textZh 给候选人看的中文参考，可空。不参与问句校验，也不送去口播。
     */
    public record SlotOutput(int slotNo, String question, String profileHook, String textZh) {

        public SlotOutput(int slotNo, String question, String profileHook) {
            this(slotNo, question, profileHook, null);
        }
    }

    /** 分类请求。 */
    public record ClassifyRequest(String question, String finalText, int roundNo,
                                  int followUpCount, String openGap) {
    }

    /** 分类响应。CLARIFICATION 时后三个字段忽略。 */
    public record ClassifyResponse(TranscriptClassification classification, FollowDecision followDecision,
                                   FollowGap gap, String quote) {
    }

    /** 澄清请求。 */
    public record ClarifyRequest(String question, String answerText) {
    }

    /** 追问请求。 */
    public record FollowUpRequest(String question, String answerText, String quote,
                                  FollowGap gap, int followUpCount) {
    }

    /**
     * 单句文本响应。
     *
     * @param textZh 给候选人看的中文参考，可空。口播仍只用 text。
     */
    public record TextResponse(String text, String textZh) {

        public TextResponse(String text) {
            this(text, null);
        }
    }

    /** 回答小节请求。 */
    public record SectionRequest(int slotNo, String question, String answerText) {
    }

    /** 回答小节响应。 */
    public record SectionResponse(int slotNo, String text) {
    }

    /** 截图分析请求。 */
    public record SnapshotRequest(int minuteMark, String mimeType, String imageBase64) {
    }

    /** 截图分析响应。 */
    public record SnapshotResponse(int minuteMark, String text) {
    }

    /** 小节条目。 */
    public record SectionItem(int slotNo, String text) {
    }

    /** 截图条目。 */
    public record SnapshotItem(int minuteMark, String text) {
    }

    /** 小节汇总请求。 */
    public record RollupRequest(List<SectionItem> sections, List<SnapshotItem> snapshots) {
    }

    /**
     * 小节汇总响应。中文可空，空白由调用方收成 null。
     *
     * @param sectionRollupZh 各槽汇总的简体中文
     * @param cameraSummaryZh 截图汇总的简体中文
     */
    public record RollupResponse(String sectionRollup, String cameraSummary,
                                 String sectionRollupZh, String cameraSummaryZh) {
    }

    /** 评分输入转写条目。 */
    public record TranscriptItem(long seq, String turnId, int slotNo, String text) {
    }

    /** 评分请求：只含计划快照与 ANSWER 转写。 */
    public record ScoreRequest(PlanSnapshot plan, List<TranscriptItem> answers) {
    }

    /**
     * 评分响应。中文可空，不参与分数。
     *
     * @param headlineZh 标题的简体中文
     * @param summaryZh  总评的简体中文
     */
    public record ScoreResponse(String headline, String summary, List<DimensionScore> dimensions,
                                List<Move> moves, List<Reframe> reframes, WorkedWell workedWell,
                                String headlineZh, String summaryZh) {
    }

    /**
     * 维度评分。
     *
     * @param reasonZh 理由的简体中文，可空
     */
    public record DimensionScore(String key, int score, String reason, List<Long> sourceSeqs, String reasonZh) {
    }

    /**
     * 行动建议。
     *
     * @param textZh 建议的简体中文，可空
     */
    public record Move(String text, String dimensionKey, List<Long> sourceSeqs, String textZh) {
    }

    /**
     * 改写建议。
     *
     * @param problemZh       问题说明的简体中文，可空
     * @param sayItLikeThisZh 建议说法的简体中文，可空。英文说法仍保留
     */
    public record Reframe(String problem, String sayItLikeThis, List<Long> sourceSeqs,
                          String problemZh, String sayItLikeThisZh) {
    }

    /**
     * 亮点。
     *
     * @param summaryZh 亮点说明的简体中文，可空
     */
    public record WorkedWell(String summary, List<Long> sourceSeqs, String summaryZh) {
    }
}
