package com.demo.interview.report.service;

import com.demo.interview.agent.AgentDtos;
import com.demo.interview.conversation.domain.TranscriptSegment;
import com.demo.interview.report.api.dto.ReportDimensionView;
import com.demo.interview.report.api.dto.ReportMoveView;
import com.demo.interview.report.api.dto.ReportReframeView;
import com.demo.interview.report.api.dto.WorkedWellView;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DemoReportBuilder 校验并收敛 Agent 评分，生成合同第 8 节报告内容。
 *
 * <p>固定三维 key；分数 0-10；moves 最多 2、reframes 最多 1、workedWell 最多 1；
 * 总分只取三维平均并保留一位小数。Agent 返回的任何引用正文一律忽略，引用只由
 * {@link GroundingService} 从本场 ANSWER 转写接地。</p>
 */
@Component
public class DemoReportBuilder {

    /** 固定维度顺序与展示名。 */
    private static final Map<String, String> DIMENSION_LABELS = orderedDimensions();
    private static final Set<String> VALID_DIMENSIONS = DIMENSION_LABELS.keySet();
    private static final int MAX_SCORE = 10;
    private static final int MAX_MOVES = 2;
    private static final int MAX_REFRAMES = 1;

    private final GroundingService groundingService;

    public DemoReportBuilder(GroundingService groundingService) {
        this.groundingService = groundingService;
    }

    /**
     * 构建报告内容。
     *
     * @param response Agent 评分响应
     * @param answers  本场 ANSWER 转写
     * @return 收敛后的报告内容
     * @throws InvalidReportException 三维缺失、重复或分数越界
     */
    public BuiltReport build(AgentDtos.ScoreResponse response, List<TranscriptSegment> answers) {
        if (response == null) {
            throw new InvalidReportException("Score response is empty");
        }
        List<ReportDimensionView> dimensions = buildDimensions(response.dimensions());
        BigDecimal overall = average(dimensions);
        List<ReportMoveView> moves = buildMoves(response.moves());
        List<ReportReframeView> reframes = buildReframes(response.reframes(), answers);
        WorkedWellView workedWell = buildWorkedWell(response.workedWell(), answers);
        return new BuiltReport(nullToEmpty(response.headline()), displayZh(response.headlineZh()),
                nullToEmpty(response.summary()), displayZh(response.summaryZh()),
                overall, MAX_SCORE, dimensions, moves, reframes, workedWell);
    }

    private List<ReportDimensionView> buildDimensions(List<AgentDtos.DimensionScore> raw) {
        Map<String, AgentDtos.DimensionScore> byKey = new LinkedHashMap<>();
        if (raw != null) {
            for (AgentDtos.DimensionScore dimension : raw) {
                if (dimension == null || !VALID_DIMENSIONS.contains(dimension.key())) {
                    continue;
                }
                if (byKey.putIfAbsent(dimension.key(), dimension) != null) {
                    throw new InvalidReportException("Duplicate dimension: " + dimension.key());
                }
            }
        }
        List<ReportDimensionView> dimensions = new ArrayList<>(DIMENSION_LABELS.size());
        for (Map.Entry<String, String> entry : DIMENSION_LABELS.entrySet()) {
            AgentDtos.DimensionScore dimension = byKey.get(entry.getKey());
            if (dimension == null) {
                throw new InvalidReportException("Missing dimension: " + entry.getKey());
            }
            if (dimension.score() < 0 || dimension.score() > MAX_SCORE) {
                throw new InvalidReportException("Dimension score out of range: " + entry.getKey());
            }
            dimensions.add(new ReportDimensionView(entry.getKey(), entry.getValue(),
                    dimension.score(), nullToEmpty(dimension.reason()), displayZh(dimension.reasonZh())));
        }
        return dimensions;
    }

    private List<ReportMoveView> buildMoves(List<AgentDtos.Move> raw) {
        List<ReportMoveView> moves = new ArrayList<>(MAX_MOVES);
        if (raw == null) {
            return moves;
        }
        for (AgentDtos.Move move : raw) {
            if (moves.size() >= MAX_MOVES) {
                break;
            }
            if (move == null || move.text() == null || move.text().isBlank()
                    || !VALID_DIMENSIONS.contains(move.dimensionKey())) {
                continue;
            }
            moves.add(new ReportMoveView(move.text().trim(), move.dimensionKey(), displayZh(move.textZh())));
        }
        return moves;
    }

    private List<ReportReframeView> buildReframes(List<AgentDtos.Reframe> raw,
                                                  List<TranscriptSegment> answers) {
        List<ReportReframeView> reframes = new ArrayList<>(MAX_REFRAMES);
        if (raw == null) {
            return reframes;
        }
        for (AgentDtos.Reframe reframe : raw) {
            if (reframes.size() >= MAX_REFRAMES) {
                break;
            }
            if (reframe == null || isBlank(reframe.problem()) || isBlank(reframe.sayItLikeThis())) {
                continue;
            }
            GroundingService.Quote quote = groundingService.ground(reframe.sourceSeqs(), answers);
            if (quote == null) {
                continue;
            }
            reframes.add(new ReportReframeView(reframe.problem().trim(), quote.text(),
                    reframe.sayItLikeThis().trim(), displayZh(reframe.problemZh()),
                    displayZh(reframe.sayItLikeThisZh())));
        }
        return reframes;
    }

    private WorkedWellView buildWorkedWell(AgentDtos.WorkedWell raw, List<TranscriptSegment> answers) {
        if (raw == null || isBlank(raw.summary())) {
            return null;
        }
        GroundingService.Quote quote = groundingService.ground(raw.sourceSeqs(), answers);
        if (quote == null) {
            return null;
        }
        return new WorkedWellView(raw.summary().trim(), quote.text(), quote.seq(), displayZh(raw.summaryZh()));
    }

    private static BigDecimal average(List<ReportDimensionView> dimensions) {
        int total = 0;
        for (ReportDimensionView dimension : dimensions) {
            total += dimension.score();
        }
        return BigDecimal.valueOf(total)
                .divide(BigDecimal.valueOf(dimensions.size()), 1, RoundingMode.HALF_UP);
    }

    private static Map<String, String> orderedDimensions() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("answer_relevance", "Answer relevance");
        labels.put("answer_structure", "Answer structure");
        labels.put("specific_examples", "Specific examples");
        return labels;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String displayZh(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /**
     * 收敛后的报告内容，speech 相关字段由生成服务从会话补齐。
     *
     * @param headline     标题
     * @param headlineZh   标题的简体中文，可空
     * @param summary      总评
     * @param summaryZh    总评的简体中文，可空
     * @param overallScore 总分
     * @param maxScore     满分
     * @param dimensions   三维
     * @param moves        行动建议
     * @param reframes     改写建议
     * @param workedWell   亮点
     */
    public record BuiltReport(String headline, String headlineZh, String summary, String summaryZh,
                              BigDecimal overallScore, int maxScore,
                              List<ReportDimensionView> dimensions, List<ReportMoveView> moves,
                              List<ReportReframeView> reframes, WorkedWellView workedWell) {
    }

    /** 评分内容不合法，报告应置 FAILED 并可重试。 */
    public static class InvalidReportException extends RuntimeException {

        public InvalidReportException(String message) {
            super(message);
        }
    }
}
