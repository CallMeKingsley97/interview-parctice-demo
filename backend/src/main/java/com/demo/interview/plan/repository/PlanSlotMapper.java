package com.demo.interview.plan.repository;

import com.demo.interview.plan.domain.PlanSlotEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * PlanSlotMapper interview_plan_slot 参数化 SQL。
 */
@Mapper
public interface PlanSlotMapper {

    @Insert("""
            INSERT INTO interview_plan_slot
                (session_id, plan_version, slot_no, question_type, focus, competency, question,
                 question_zh, profile_hook, follow_up_count, open_gap, completed, completed_at, created_at, updated_at)
            VALUES
                (#{sessionId}, #{planVersion}, #{slotNo}, #{questionType}, #{focus}, #{competency},
                 #{question}, #{questionZh}, #{profileHook}, #{followUpCount}, #{openGap}, #{completed},
                 #{completedAt}, #{createdAt}, #{updatedAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(PlanSlotEntity slot);

    @Select("""
            SELECT id, session_id, plan_version, slot_no, question_type, focus, competency, question,
                   question_zh, profile_hook, follow_up_count, open_gap, completed, completed_at, created_at, updated_at
            FROM interview_plan_slot
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion}
            ORDER BY slot_no
            """)
    List<PlanSlotEntity> listByVersion(@Param("sessionId") String sessionId,
                                       @Param("planVersion") int planVersion);

    @Select("""
            SELECT id, session_id, plan_version, slot_no, question_type, focus, competency, question,
                   question_zh, profile_hook, follow_up_count, open_gap, completed, completed_at, created_at, updated_at
            FROM interview_plan_slot
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion} AND slot_no = #{slotNo}
            """)
    PlanSlotEntity findSlot(@Param("sessionId") String sessionId,
                            @Param("planVersion") int planVersion,
                            @Param("slotNo") int slotNo);

    @Update("""
            UPDATE interview_plan_slot
            SET question = #{question}, profile_hook = #{profileHook}, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND plan_version = #{planVersion} AND slot_no = #{slotNo}
            """)
    int updateQuestion(@Param("sessionId") String sessionId,
                       @Param("planVersion") int planVersion,
                       @Param("slotNo") int slotNo,
                       @Param("question") String question,
                       @Param("profileHook") String profileHook,
                       @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_plan_slot
            SET follow_up_count = follow_up_count + 1,
                open_gap = COALESCE(open_gap, #{gap}),
                updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND slot_no = #{slotNo}
              AND follow_up_count = #{expectedCount} AND completed = FALSE
            """)
    int incrementFollowUpCount(@Param("sessionId") String sessionId,
                               @Param("slotNo") int slotNo,
                               @Param("expectedCount") int expectedCount,
                               @Param("gap") String gap,
                               @Param("updatedAt") OffsetDateTime updatedAt);

    @Update("""
            UPDATE interview_plan_slot
            SET completed = TRUE, completed_at = #{completedAt}, updated_at = #{completedAt}
            WHERE session_id = #{sessionId} AND slot_no = #{slotNo} AND completed = FALSE
            """)
    int completeSlot(@Param("sessionId") String sessionId,
                     @Param("slotNo") int slotNo,
                     @Param("completedAt") OffsetDateTime completedAt);
}
