package com.demo.interview.report.api.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * ReportView 合同第 8 节 READY 报告形状。
 *
 * @param headline         标题
 * @param summary          总评
 * @param overallScore     总分，三维平均保留一位小数
 * @param maxScore         满分
 * @param dimensions       固定三维
 * @param moves            最多 2 条
 * @param reframes         最多 1 条
 * @param workedWell       最多 1 组
 * @param sectionRollup    各槽回答小节汇总
 * @param cameraSummary    截图分析汇总，可为空
 * @param speechMode       本场语音模式
 * @param speechModeReason 模式原因
 * @param transcriptSource 转写来源
 * @param headlineZh       标题的简体中文，可空
 * @param summaryZh        总评的简体中文，可空
 * @param sectionRollupZh  各槽汇总的简体中文，可空
 * @param cameraSummaryZh  截图汇总的简体中文，可空
 */
public record ReportView(String headline,
                         String summary,
                         BigDecimal overallScore,
                         int maxScore,
                         List<ReportDimensionView> dimensions,
                         List<ReportMoveView> moves,
                         List<ReportReframeView> reframes,
                         WorkedWellView workedWell,
                         String sectionRollup,
                         String cameraSummary,
                         String speechMode,
                         String speechModeReason,
                         String transcriptSource,
                         String headlineZh,
                         String summaryZh,
                         String sectionRollupZh,
                         String cameraSummaryZh) {
}
