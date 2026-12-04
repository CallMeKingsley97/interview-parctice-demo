package com.demo.interview.conversation.service;

import com.demo.interview.conversation.repository.TranscriptMapper;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TranscriptSequencer 为每个会话原子分配 transcript seq。
 *
 * <p>首次分配时从数据库当前最大 seq 初始化，随后只在本进程内递增；
 * 数据库唯一约束 {@code uk_transcript_session_seq} 作为兜底。</p>
 */
@Component
public class TranscriptSequencer {

    private final TranscriptMapper transcriptMapper;
    private final ConcurrentHashMap<String, AtomicLong> sequences = new ConcurrentHashMap<>();

    public TranscriptSequencer(TranscriptMapper transcriptMapper) {
        this.transcriptMapper = transcriptMapper;
    }

    /**
     * 分配会话内下一个序号。
     *
     * @param sessionId 会话 ID
     * @return 从 1 开始递增的序号
     */
    public long next(String sessionId) {
        AtomicLong sequence = sequences.computeIfAbsent(sessionId,
                key -> new AtomicLong(transcriptMapper.maxSeq(key)));
        return sequence.incrementAndGet();
    }

    /**
     * 会话结束后释放内存状态。
     *
     * @param sessionId 会话 ID
     */
    public void cleanup(String sessionId) {
        sequences.remove(sessionId);
    }
}
