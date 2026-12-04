package com.demo.interview.report.repository;

import com.demo.interview.report.domain.SnapshotEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * SnapshotMapper interview_snapshot 参数化 SQL。
 */
@Mapper
public interface SnapshotMapper {

    @Insert("""
            INSERT INTO interview_snapshot
                (session_id, minute_mark, mime_type, image_data, analysis_text, created_at, updated_at)
            VALUES
                (#{sessionId}, #{minuteMark}, #{mimeType}, #{imageData}, #{analysisText},
                 #{createdAt}, #{updatedAt})
            """)
    int insert(SnapshotEntity snapshot);

    @Select("""
            SELECT id, session_id, minute_mark, mime_type, analysis_text, created_at, updated_at
            FROM interview_snapshot
            WHERE session_id = #{sessionId} AND minute_mark = #{minuteMark}
            """)
    SnapshotEntity findByMinute(@Param("sessionId") String sessionId,
                                @Param("minuteMark") int minuteMark);

    @Select("""
            SELECT id, session_id, minute_mark, mime_type, analysis_text, created_at, updated_at
            FROM interview_snapshot
            WHERE session_id = #{sessionId}
            ORDER BY minute_mark ASC
            """)
    List<SnapshotEntity> listBySession(@Param("sessionId") String sessionId);

    @Update("""
            UPDATE interview_snapshot
            SET analysis_text = #{analysisText}, updated_at = #{updatedAt}
            WHERE session_id = #{sessionId} AND minute_mark = #{minuteMark}
            """)
    int updateAnalysis(@Param("sessionId") String sessionId,
                       @Param("minuteMark") int minuteMark,
                       @Param("analysisText") String analysisText,
                       @Param("updatedAt") OffsetDateTime updatedAt);
}
