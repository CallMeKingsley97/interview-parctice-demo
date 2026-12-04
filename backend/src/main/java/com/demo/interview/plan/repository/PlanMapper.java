package com.demo.interview.plan.repository;

import com.demo.interview.plan.domain.PlanEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

/**
 * PlanMapper interview_plan 参数化 SQL。
 */
@Mapper
public interface PlanMapper {

    @Insert("""
            INSERT INTO interview_plan
                (session_id, plan_version, seniority, candidate_brief, role_summary, fit_summary,
                 question_count, status, error_code, error_message, created_at, updated_at)
            VALUES
                (#{sessionId}, #{planVersion}, #{seniority}, #{candidateBrief}, #{roleSummary},
                 #{fitSummary}, #{questionCount}, #{status}, #{errorCode}, #{errorMessage},
                 #{createdAt}, #{updatedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(PlanEntity plan);

    @Select("""
            SELECT id, session_id, plan_version, seniority, candidate_brief, role_summary,
                   fit_summary, question_count, status, error_code, error_message, created_at, updated_at
            FROM interview_plan
            WHERE session_id = #{sessionId}
            ORDER BY plan_version DESC
            LIMIT 1
            """)
    PlanEntity findLatest(@Param("sessionId") String sessionId);

    @Select("""
            SELECT id, session_id, plan_version, seniority, candidate_brief, role_summary,
                   fit_summary, question_count, status, error_code, error_message, created_at, updated_at
            FROM interview_plan
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion}
            """)
    PlanEntity findByVersion(@Param("sessionId") String sessionId, @Param("planVersion") int planVersion);

    @Select("""
            SELECT COALESCE(MAX(plan_version), 0)
            FROM interview_plan
            WHERE session_id = #{sessionId}
            """)
    int maxVersion(@Param("sessionId") String sessionId);

    @Update("""
            UPDATE interview_plan
            SET question_count = #{questionCount}, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion}
            """)
    int updateQuestionCount(@Param("sessionId") String sessionId,
                            @Param("planVersion") int planVersion,
                            @Param("questionCount") int questionCount,
                            @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_plan
            SET seniority = #{seniority}, candidate_brief = #{candidateBrief},
                role_summary = #{roleSummary}, fit_summary = #{fitSummary},
                status = #{status}, error_code = #{errorCode}, error_message = #{errorMessage},
                updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion}
            """)
    int updateContent(@Param("sessionId") String sessionId,
                      @Param("planVersion") int planVersion,
                      @Param("seniority") String seniority,
                      @Param("candidateBrief") String candidateBrief,
                      @Param("roleSummary") String roleSummary,
                      @Param("fitSummary") String fitSummary,
                      @Param("status") String status,
                      @Param("errorCode") String errorCode,
                      @Param("errorMessage") String errorMessage,
                      @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_plan
            SET status = #{toStatus}, error_code = #{errorCode}, error_message = #{errorMessage},
                updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion} AND status = #{fromStatus}
            """)
    int casStatus(@Param("sessionId") String sessionId,
                  @Param("planVersion") int planVersion,
                  @Param("fromStatus") String fromStatus,
                  @Param("toStatus") String toStatus,
                  @Param("errorCode") String errorCode,
                  @Param("errorMessage") String errorMessage,
                  @Param("updatedAt") OffsetDateTime updatedAt);
}
