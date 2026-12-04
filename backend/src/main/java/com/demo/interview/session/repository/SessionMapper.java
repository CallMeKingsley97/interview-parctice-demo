package com.demo.interview.session.repository;

import com.demo.interview.session.domain.SessionEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;

/**
 * SessionMapper interview_session 参数化 SQL。
 */
@Mapper
public interface SessionMapper {

    @Insert("""
            INSERT INTO interview_session
                (id, job_title, company, jd_text, resume_text, question_types, language,
                 requested_speech_mode, effective_speech_mode, speech_mode_reason, session_status,
                 plan_status, report_status, question_count, duration_ms, silence_ms, camera_enabled,
                 config_snapshot, started_at, ended_at, version, created_at, updated_at)
            VALUES
                (#{id}, #{jobTitle}, #{company}, #{jdText}, #{resumeText}, #{questionTypes}, #{language},
                 #{requestedSpeechMode}, #{effectiveSpeechMode}, #{speechModeReason}, #{sessionStatus},
                 #{planStatus}, #{reportStatus}, #{questionCount}, #{durationMs}, #{silenceMs},
                 #{cameraEnabled}, #{configSnapshot}, #{startedAt}, #{endedAt}, #{version},
                 #{createdAt}, #{updatedAt})
            """)
    int insert(SessionEntity session);

    @Select("""
            SELECT id, job_title, company, jd_text, resume_text, question_types, language,
                   requested_speech_mode, effective_speech_mode, speech_mode_reason, session_status,
                   plan_status, report_status, question_count, duration_ms, silence_ms, camera_enabled,
                   config_snapshot, started_at, ended_at, version, created_at, updated_at
            FROM interview_session
            WHERE id = #{id}
            """)
    SessionEntity findById(@Param("id") String id);

    @Select("SELECT COUNT(*) FROM interview_session WHERE session_status IN ('CREATED', 'IN_PROGRESS', 'ENDING')")
    int countActive();

    @Update("""
            UPDATE interview_session
            SET session_status = #{toStatus}, started_at = #{startedAt},
                version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id} AND session_status = #{fromStatus} AND version = #{version}
            """)
    int casStart(@Param("id") String id,
                 @Param("fromStatus") String fromStatus,
                 @Param("toStatus") String toStatus,
                 @Param("startedAt") OffsetDateTime startedAt,
                 @Param("version") int version,
                 @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_session
            SET session_status = #{toStatus}, ended_at = #{endedAt},
                version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id} AND session_status = #{fromStatus}
            """)
    int casSessionStatus(@Param("id") String id,
                         @Param("fromStatus") String fromStatus,
                         @Param("toStatus") String toStatus,
                         @Param("endedAt") OffsetDateTime endedAt,
                         @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_session
            SET question_count = #{questionCount}, version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updateQuestionCount(@Param("id") String id,
                            @Param("questionCount") int questionCount,
                            @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_session
            SET plan_status = #{planStatus}, version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updatePlanStatus(@Param("id") String id,
                         @Param("planStatus") String planStatus,
                         @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_session
            SET report_status = #{reportStatus}, version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updateReportStatus(@Param("id") String id,
                           @Param("reportStatus") String reportStatus,
                           @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_session
            SET effective_speech_mode = #{effectiveMode}, speech_mode_reason = #{reason},
                version = version + 1, updated_at = #{updatedAt}
            WHERE id = #{id}
              AND (effective_speech_mode <> #{effectiveMode} OR speech_mode_reason <> #{reason})
            """)
    int updateSpeechFallback(@Param("id") String id,
                             @Param("effectiveMode") String effectiveMode,
                             @Param("reason") String reason,
                             @Param("updatedAt") OffsetDateTime updatedAt);
}
