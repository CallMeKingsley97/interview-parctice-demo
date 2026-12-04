package com.demo.interview.report.repository;

import com.demo.interview.report.domain.ReportEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * ReportMapper interview_report 参数化 SQL，全部显式列名。
 */
@Mapper
public interface ReportMapper {

    @Insert("""
            INSERT INTO interview_report
                (session_id, status, headline, headline_zh, summary, summary_zh, overall_score, max_score,
                 dimensions, moves, reframes, worked_well, section_rollup, section_rollup_zh,
                 camera_summary, camera_summary_zh, speech_mode, speech_mode_reason,
                 transcript_source, error_message, created_at, updated_at)
            VALUES
                (#{sessionId}, #{status}, #{headline}, #{headlineZh}, #{summary}, #{summaryZh},
                 #{overallScore}, #{maxScore},
                 #{dimensions}, #{moves}, #{reframes}, #{workedWell}, #{sectionRollup}, #{sectionRollupZh},
                 #{cameraSummary}, #{cameraSummaryZh},
                 #{speechMode}, #{speechModeReason}, #{transcriptSource}, #{errorMessage},
                 #{createdAt}, #{updatedAt})
            """)
    int insert(ReportEntity report);

    @Select("""
            SELECT id, session_id, status, headline, headline_zh, summary, summary_zh, overall_score, max_score,
                   dimensions, moves, reframes, worked_well, section_rollup, section_rollup_zh,
                   camera_summary, camera_summary_zh, speech_mode,
                   speech_mode_reason, transcript_source, error_message, created_at, updated_at
            FROM interview_report
            WHERE session_id = #{sessionId}
            """)
    ReportEntity findBySessionId(@Param("sessionId") String sessionId);

    @Update("""
            UPDATE interview_report
            SET status = #{toStatus}, error_message = NULL, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND status = #{fromStatus}
            """)
    int casStatus(@Param("sessionId") String sessionId,
                  @Param("fromStatus") String fromStatus,
                  @Param("toStatus") String toStatus,
                  @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_report
            SET status = 'READY', headline = #{headline}, headline_zh = #{headlineZh},
                summary = #{summary}, summary_zh = #{summaryZh},
                overall_score = #{overallScore}, max_score = #{maxScore}, dimensions = #{dimensions},
                moves = #{moves}, reframes = #{reframes}, worked_well = #{workedWell},
                section_rollup = #{sectionRollup}, section_rollup_zh = #{sectionRollupZh},
                camera_summary = #{cameraSummary}, camera_summary_zh = #{cameraSummaryZh},
                speech_mode = #{speechMode}, speech_mode_reason = #{speechModeReason},
                transcript_source = #{transcriptSource}, error_message = NULL, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND status = 'GENERATING'
            """)
    int updateReady(@Param("sessionId") String sessionId,
                    @Param("headline") String headline,
                    @Param("headlineZh") String headlineZh,
                    @Param("summary") String summary,
                    @Param("summaryZh") String summaryZh,
                    @Param("overallScore") BigDecimal overallScore,
                    @Param("maxScore") int maxScore,
                    @Param("dimensions") String dimensions,
                    @Param("moves") String moves,
                    @Param("reframes") String reframes,
                    @Param("workedWell") String workedWell,
                    @Param("sectionRollup") String sectionRollup,
                    @Param("sectionRollupZh") String sectionRollupZh,
                    @Param("cameraSummary") String cameraSummary,
                    @Param("cameraSummaryZh") String cameraSummaryZh,
                    @Param("speechMode") String speechMode,
                    @Param("speechModeReason") String speechModeReason,
                    @Param("transcriptSource") String transcriptSource,
                    @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_report
            SET status = 'EMPTY', overall_score = NULL, max_score = NULL, dimensions = NULL,
                moves = NULL, reframes = NULL, worked_well = NULL, error_message = NULL,
                updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND status = 'GENERATING'
            """)
    int updateEmpty(@Param("sessionId") String sessionId,
                    @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_report
            SET status = 'FAILED', error_message = #{errorMessage}, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND status = 'GENERATING'
            """)
    int updateFailed(@Param("sessionId") String sessionId,
                     @Param("errorMessage") String errorMessage,
                     @Param("updatedAt") OffsetDateTime updatedAt);
}
