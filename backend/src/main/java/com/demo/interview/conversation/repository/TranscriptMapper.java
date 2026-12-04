package com.demo.interview.conversation.repository;

import com.demo.interview.conversation.domain.TranscriptSegment;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * TranscriptMapper transcript_segment 参数化 SQL，显式列名，无 SELECT *。
 */
@Mapper
public interface TranscriptMapper {

    @Insert("""
            INSERT INTO transcript_segment
                (session_id, seq, turn_id, round_no, slot_no, speaker, text, final,
                 source, classification, created_at)
            VALUES
                (#{sessionId}, #{seq}, #{turnId}, #{roundNo}, #{slotNo}, #{speaker}, #{text},
                 #{finalSegment}, #{source}, #{classification}, #{createdAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TranscriptSegment segment);

    @Update("""
            UPDATE transcript_segment
            SET classification = #{classification}
            WHERE session_id = #{sessionId} AND seq = #{seq}
            """)
    int updateClassification(@Param("sessionId") String sessionId,
                             @Param("seq") long seq,
                             @Param("classification") String classification);

    @Select("""
            SELECT id, session_id, seq, turn_id, round_no, slot_no, speaker, text, final,
                   source, classification, created_at
            FROM transcript_segment
            WHERE session_id = #{sessionId}
            ORDER BY seq
            """)
    @Results(id = "transcriptSegmentMap", value = {
            @Result(column = "id", property = "id"),
            @Result(column = "session_id", property = "sessionId"),
            @Result(column = "seq", property = "seq"),
            @Result(column = "turn_id", property = "turnId"),
            @Result(column = "round_no", property = "roundNo"),
            @Result(column = "slot_no", property = "slotNo"),
            @Result(column = "speaker", property = "speaker"),
            @Result(column = "text", property = "text"),
            @Result(column = "final", property = "finalSegment"),
            @Result(column = "source", property = "source"),
            @Result(column = "classification", property = "classification"),
            @Result(column = "created_at", property = "createdAt")
    })
    List<TranscriptSegment> listBySession(@Param("sessionId") String sessionId);

    @Select("""
            SELECT id, session_id, seq, turn_id, round_no, slot_no, speaker, text, final,
                   source, classification, created_at
            FROM transcript_segment
            WHERE session_id = #{sessionId} AND classification = 'ANSWER'
            ORDER BY seq
            """)
    @ResultMap("transcriptSegmentMap")
    List<TranscriptSegment> listAnswers(@Param("sessionId") String sessionId);

    @Select("""
            SELECT id, session_id, seq, turn_id, round_no, slot_no, speaker, text, final,
                   source, classification, created_at
            FROM transcript_segment
            WHERE session_id = #{sessionId} AND slot_no = #{slotNo} AND classification = 'ANSWER'
            ORDER BY seq
            """)
    @ResultMap("transcriptSegmentMap")
    List<TranscriptSegment> listAnswersForSlot(@Param("sessionId") String sessionId,
                                               @Param("slotNo") int slotNo);

    @Select("SELECT COALESCE(MAX(seq), 0) FROM transcript_segment WHERE session_id = #{sessionId}")
    long maxSeq(@Param("sessionId") String sessionId);
}
