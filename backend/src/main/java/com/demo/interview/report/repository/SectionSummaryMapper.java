package com.demo.interview.report.repository;

import com.demo.interview.report.domain.SectionSummaryEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * SectionSummaryMapper interview_section_summary 参数化 SQL。
 */
@Mapper
public interface SectionSummaryMapper {

    @Insert("""
            INSERT INTO interview_section_summary
                (session_id, slot_no, text, created_at, updated_at)
            VALUES
                (#{sessionId}, #{slotNo}, #{text}, #{createdAt}, #{updatedAt})
            """)
    int insert(SectionSummaryEntity summary);

    @Select("""
            SELECT id, session_id, slot_no, text, created_at, updated_at
            FROM interview_section_summary
            WHERE session_id = #{sessionId} AND slot_no = #{slotNo}
            """)
    SectionSummaryEntity findBySlot(@Param("sessionId") String sessionId,
                                    @Param("slotNo") int slotNo);

    @Select("""
            SELECT id, session_id, slot_no, text, created_at, updated_at
            FROM interview_section_summary
            WHERE session_id = #{sessionId}
            ORDER BY slot_no ASC
            """)
    List<SectionSummaryEntity> listBySession(@Param("sessionId") String sessionId);
}
