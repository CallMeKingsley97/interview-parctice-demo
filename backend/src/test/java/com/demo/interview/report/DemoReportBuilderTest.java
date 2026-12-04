package com.demo.interview.report;

import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.conversation.domain.TranscriptSegment;
import com.demo.interview.report.api.dto.ReportDimensionView;
import com.demo.interview.report.api.dto.ReportMoveView;
import com.demo.interview.report.service.DemoReportBuilder;
import com.demo.interview.report.service.GroundingService;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DemoReportBuilder 合同第 8 节：三维校验、moves≤2、reframes≤1、workedWell≤1、总分平均一位小数、
 * 引用只来自本场 ANSWER 连续原文。
 */
class DemoReportBuilderTest {

    private static final InterviewProperties PROPS =
            TestProperties.withReport(TestProperties.defaults(), new InterviewProperties.Report(1, 4, 8, 32));

    private final GroundingService grounding = new GroundingService(PROPS);
    private final DemoReportBuilder builder = new DemoReportBuilder(grounding);

    private static List<TranscriptSegment> answers() {
        List<TranscriptSegment> segments = new ArrayList<>();
        segments.add(segment(1, "I led the billing migration to Azure and cut latency by forty percent."));
        segments.add(segment(2, "We measured p95 latency and rolled out gradually to reduce risk."));
        return segments;
    }

    private static TranscriptSegment segment(long seq, String text) {
        TranscriptSegment segment = new TranscriptSegment();
        segment.setSeq(seq);
        segment.setText(text);
        return segment;
    }

    private static AgentDtos.DimensionScore dimension(String key, int score) {
        return new AgentDtos.DimensionScore(key, score, "reason", List.of(1L), null);
    }

    private static List<AgentDtos.DimensionScore> validDimensions(int relevance, int structure, int examples) {
        return List.of(
                dimension("answer_relevance", relevance),
                dimension("answer_structure", structure),
                dimension("specific_examples", examples));
    }

    private static AgentDtos.ScoreResponse response(List<AgentDtos.DimensionScore> dimensions,
                                                    List<AgentDtos.Move> moves,
                                                    List<AgentDtos.Reframe> reframes,
                                                    AgentDtos.WorkedWell workedWell) {
        return new AgentDtos.ScoreResponse("Headline", "Summary", dimensions, moves, reframes, workedWell,
                null, null);
    }

    @Test
    void fixedThreeDimensionsInStableOrder() {
        AgentDtos.ScoreResponse score = response(validDimensions(8, 7, 9), List.of(), List.of(), null);
        DemoReportBuilder.BuiltReport built = builder.build(score, answers());
        assertThat(built.dimensions()).extracting(ReportDimensionView::key)
                .containsExactly("answer_relevance", "answer_structure", "specific_examples");
        assertThat(built.dimensions()).extracting(ReportDimensionView::label)
                .containsExactly("Answer relevance", "Answer structure", "Specific examples");
        assertThat(built.maxScore()).isEqualTo(10);
    }

    @Test
    void overallScoreIsAverageRoundedToOneDecimal() {
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), List.of(), List.of(), null), answers());
        // (8+7+9)/3 = 8.0
        assertThat(built.overallScore()).isEqualByComparingTo(new BigDecimal("8.0"));

        DemoReportBuilder.BuiltReport rounding = builder.build(
                response(validDimensions(7, 8, 8), List.of(), List.of(), null), answers());
        // 23/3 = 7.666... → 7.7 (HALF_UP)
        assertThat(rounding.overallScore()).isEqualByComparingTo(new BigDecimal("7.7"));

        DemoReportBuilder.BuiltReport down = builder.build(
                response(validDimensions(3, 3, 4), List.of(), List.of(), null), answers());
        // 10/3 = 3.333... → 3.3
        assertThat(down.overallScore()).isEqualByComparingTo(new BigDecimal("3.3"));
    }

    @Test
    void missingOrDuplicateOrOutOfRangeDimensionFails() {
        assertThatThrownBy(() -> builder.build(
                response(List.of(dimension("answer_relevance", 8), dimension("answer_structure", 7)),
                        List.of(), List.of(), null), answers()))
                .isInstanceOf(DemoReportBuilder.InvalidReportException.class)
                .hasMessageContaining("Missing dimension");

        assertThatThrownBy(() -> builder.build(
                response(List.of(dimension("answer_relevance", 8), dimension("answer_relevance", 7),
                        dimension("answer_structure", 7), dimension("specific_examples", 7)),
                        List.of(), List.of(), null), answers()))
                .isInstanceOf(DemoReportBuilder.InvalidReportException.class)
                .hasMessageContaining("Duplicate dimension");

        assertThatThrownBy(() -> builder.build(
                response(validDimensions(11, 7, 7), List.of(), List.of(), null), answers()))
                .isInstanceOf(DemoReportBuilder.InvalidReportException.class)
                .hasMessageContaining("out of range");

        assertThatThrownBy(() -> builder.build(
                response(validDimensions(-1, 7, 7), List.of(), List.of(), null), answers()))
                .isInstanceOf(DemoReportBuilder.InvalidReportException.class);
    }

    @Test
    void unknownDimensionKeysAreIgnored() {
        List<AgentDtos.DimensionScore> dimensions = new ArrayList<>(validDimensions(8, 7, 9));
        dimensions.add(dimension("communication", 10));
        DemoReportBuilder.BuiltReport built = builder.build(
                response(dimensions, List.of(), List.of(), null), answers());
        assertThat(built.dimensions()).hasSize(3);
        assertThat(built.dimensions()).extracting(ReportDimensionView::key)
                .doesNotContain("communication");
    }

    @Test
    void movesAreCappedAtTwoAndRequireValidDimensionKey() {
        List<AgentDtos.Move> moves = List.of(
                new AgentDtos.Move("Quantify impact", "answer_relevance", List.of(), null),
                new AgentDtos.Move("Use STAR", "answer_structure", List.of(), null),
                new AgentDtos.Move("Third move must be dropped", "specific_examples", List.of(), null),
                new AgentDtos.Move("Unknown key must be dropped", "unknown", List.of(), null));
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), moves, List.of(), null), answers());
        assertThat(built.moves()).hasSize(2);
        assertThat(built.moves()).extracting(ReportMoveView::text)
                .containsExactly("Quantify impact", "Use STAR");
    }

    @Test
    void reframesAreCappedAtOneAndGroundedInAnswers() {
        List<AgentDtos.Reframe> reframes = List.of(
                new AgentDtos.Reframe("Vague start", "I led the billing migration to Azure...", List.of(1L), null, null),
                new AgentDtos.Reframe("Second must be dropped", "Anything else", List.of(2L), null, null));
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), List.of(), reframes, null), answers());
        assertThat(built.reframes()).hasSize(1);
        assertThat(built.reframes().get(0).whatYouSaid())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
    }

    @Test
    void reframeWithoutGroundingIsDropped() {
        // sourceSeq 不在本场 ANSWER 中 → 接地失败 → 丢弃。
        List<AgentDtos.Reframe> reframes = List.of(
                new AgentDtos.Reframe("Problem", "say it like this", List.of(99L), null, null));
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), List.of(), reframes, null), answers());
        assertThat(built.reframes()).isEmpty();
    }

    @Test
    void workedWellRequiresGroundingAndQuoteComesFromTranscript() {
        AgentDtos.WorkedWell grounded = new AgentDtos.WorkedWell(
                "Clear ownership", List.of(2L), null);
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), List.of(), List.of(), grounded), answers());
        assertThat(built.workedWell()).isNotNull();
        assertThat(built.workedWell().summary()).isEqualTo("Clear ownership");
        assertThat(built.workedWell().quote())
                .isEqualTo("We measured p95 latency and rolled out gradually to reduce risk.");
        assertThat(built.workedWell().quoteSourceSeq()).isEqualTo(2L);

        AgentDtos.WorkedWell ungrounded = new AgentDtos.WorkedWell("No source", List.of(42L), null);
        DemoReportBuilder.BuiltReport dropped = builder.build(
                response(validDimensions(8, 7, 9), List.of(), List.of(), ungrounded), answers());
        assertThat(dropped.workedWell()).isNull();
    }

    @Test
    void agentSuppliedQuoteTextIsIgnored() {
        // AgentDtos.Reframe 没有原始引用正文字段；引用必须由 GroundingService 截取。
        // 用不存在的 seq 验证 Agent 内容不会自行变成引用。
        AgentDtos.Reframe forged = new AgentDtos.Reframe("Problem",
                "This is a fabricated quote that never appears", List.of(99L), null, null);
        DemoReportBuilder.BuiltReport built = builder.build(
                response(validDimensions(8, 7, 9), List.of(), List.of(forged), null), answers());
        assertThat(built.reframes()).isEmpty();
    }

    @Test
    void chineseProseIsKeptAndQuotesStayInTheTranscript() {
        AgentDtos.ScoreResponse score = new AgentDtos.ScoreResponse(
                "Headline", "Summary",
                List.of(new AgentDtos.DimensionScore("answer_relevance", 8, "reason", List.of(1L), " 相关 "),
                        new AgentDtos.DimensionScore("answer_structure", 7, "reason", List.of(1L), ""),
                        new AgentDtos.DimensionScore("specific_examples", 9, "reason", List.of(1L), null)),
                List.of(new AgentDtos.Move("Quantify impact", "answer_relevance", List.of(), "量化结果")),
                List.of(new AgentDtos.Reframe("Vague start", "I led the billing migration to Azure...",
                        List.of(1L), "开头含糊", "我主导了迁移。")),
                new AgentDtos.WorkedWell("Clear ownership", List.of(1L), "所有权清楚"),
                "标题", "总评");
        DemoReportBuilder.BuiltReport built = builder.build(score, answers());
        assertThat(built.headlineZh()).isEqualTo("标题");
        assertThat(built.summaryZh()).isEqualTo("总评");
        assertThat(built.dimensions().get(0).reasonZh()).isEqualTo("相关");
        assertThat(built.dimensions().get(1).reasonZh()).isNull();
        assertThat(built.moves().get(0).textZh()).isEqualTo("量化结果");
        assertThat(built.reframes().get(0).problemZh()).isEqualTo("开头含糊");
        assertThat(built.reframes().get(0).sayItLikeThisZh()).isEqualTo("我主导了迁移。");
        assertThat(built.reframes().get(0).sayItLikeThis()).isEqualTo("I led the billing migration to Azure...");
        assertThat(built.reframes().get(0).whatYouSaid())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
        assertThat(built.workedWell().summaryZh()).isEqualTo("所有权清楚");
        assertThat(built.workedWell().quote())
                .isEqualTo("I led the billing migration to Azure and cut latency by forty percent.");
    }

    @Test
    void nullScoreResponseFails() {
        assertThatThrownBy(() -> builder.build(null, answers()))
                .isInstanceOf(DemoReportBuilder.InvalidReportException.class);
    }

    @Test
    void nullListsAreTreatedAsEmpty() {
        AgentDtos.ScoreResponse score = new AgentDtos.ScoreResponse(null, null, validDimensions(5, 5, 5),
                null, null, null, "  ", "");
        DemoReportBuilder.BuiltReport built = builder.build(score, List.of());
        assertThat(built.headline()).isEmpty();
        assertThat(built.headlineZh()).isNull();
        assertThat(built.summary()).isEmpty();
        assertThat(built.summaryZh()).isNull();
        assertThat(built.moves()).isEmpty();
        assertThat(built.reframes()).isEmpty();
        assertThat(built.workedWell()).isNull();
    }
}
