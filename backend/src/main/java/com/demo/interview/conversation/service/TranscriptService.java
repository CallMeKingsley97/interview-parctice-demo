package com.demo.interview.conversation.service;

import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.common.type.TranscriptSource;
import com.demo.interview.conversation.domain.TranscriptSegment;
import com.demo.interview.conversation.repository.TranscriptMapper;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * TranscriptService 定稿转写落库与查询。
 *
 * <p>只落库 final=true 的候选人转写；classification 先为空，分类完成后回写。</p>
 */
@Service
public class TranscriptService {

    private static final String SPEAKER_CANDIDATE = "CANDIDATE";

    private final TranscriptMapper transcriptMapper;
    private final TranscriptSequencer transcriptSequencer;

    public TranscriptService(TranscriptMapper transcriptMapper, TranscriptSequencer transcriptSequencer) {
        this.transcriptMapper = transcriptMapper;
        this.transcriptSequencer = transcriptSequencer;
    }

    /**
     * 落库一条定稿候选人转写并返回会话内序号。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @param roundNo   回合号
     * @param slotNo    当前槽号，可为 null
     * @param text      定稿文本
     * @param source    转写来源
     * @return 会话内 seq
     */
    public long appendFinal(String sessionId, String turnId, int roundNo, Integer slotNo,
                            String text, TranscriptSource source) {
        long seq = transcriptSequencer.next(sessionId);
        TranscriptSegment segment = new TranscriptSegment();
        segment.setSessionId(sessionId);
        segment.setSeq(seq);
        segment.setTurnId(turnId);
        segment.setRoundNo(roundNo);
        segment.setSlotNo(slotNo);
        segment.setSpeaker(SPEAKER_CANDIDATE);
        segment.setText(text);
        segment.setFinalSegment(true);
        segment.setSource(source);
        segment.setClassification(null);
        segment.setCreatedAt(OffsetDateTime.now());
        transcriptMapper.insert(segment);
        return seq;
    }

    /**
     * 分类完成后回写分类。
     *
     * @param sessionId      会话 ID
     * @param seq            转写序号
     * @param classification 分类
     */
    public void updateClassification(String sessionId, long seq, TranscriptClassification classification) {
        transcriptMapper.updateClassification(sessionId, seq,
                classification == null ? null : classification.name());
    }

    /**
     * 查询本场全部 ANSWER 转写，按 seq 升序。
     *
     * @param sessionId 会话 ID
     * @return 转写列表
     */
    public List<TranscriptSegment> listAnswers(String sessionId) {
        return transcriptMapper.listAnswers(sessionId);
    }

    /**
     * 查询某槽的 ANSWER 转写，按 seq 升序。
     *
     * @param sessionId 会话 ID
     * @param slotNo    槽号
     * @return 转写列表
     */
    public List<TranscriptSegment> listAnswersForSlot(String sessionId, int slotNo) {
        return transcriptMapper.listAnswersForSlot(sessionId, slotNo);
    }

    /**
     * 查询本场全部转写（含澄清），按 seq 升序。
     *
     * @param sessionId 会话 ID
     * @return 转写列表
     */
    public List<TranscriptSegment> listAll(String sessionId) {
        return transcriptMapper.listBySession(sessionId);
    }
}
