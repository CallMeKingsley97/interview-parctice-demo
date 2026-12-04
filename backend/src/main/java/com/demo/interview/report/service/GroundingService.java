package com.demo.interview.report.service;

import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.conversation.domain.TranscriptSegment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * GroundingService 只从本场 ANSWER 转写截取引用原文。
 *
 * <p>引用必须是转写文本的连续子串；接地失败按 {@code interview.report.max-grounding-retries}
 * 重试，仍失败返回 null 由调用方丢弃条目。简历与截图分析不得作为引用来源。</p>
 */
@Service
public class GroundingService {

    private static final Logger log = LoggerFactory.getLogger(GroundingService.class);

    private final InterviewProperties properties;

    public GroundingService(InterviewProperties properties) {
        this.properties = properties;
    }

    /**
     * 按来源 seq 接地一条引用。
     *
     * @param sourceSeqs 来源 seq 列表
     * @param answers    本场 ANSWER 转写，按 seq 升序
     * @return 接地结果，失败返回 null
     */
    public Quote ground(List<Long> sourceSeqs, List<TranscriptSegment> answers) {
        if (sourceSeqs == null || sourceSeqs.isEmpty() || answers == null || answers.isEmpty()) {
            return null;
        }
        Map<Long, String> bySeq = new HashMap<>();
        for (TranscriptSegment segment : answers) {
            if (segment.getText() != null && !segment.getText().isBlank()) {
                bySeq.put(segment.getSeq(), segment.getText());
            }
        }
        int attempts = 1 + Math.max(0, properties.report().maxGroundingRetries());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            for (Long seq : sourceSeqs) {
                if (seq == null) {
                    continue;
                }
                String text = bySeq.get(seq);
                if (text == null) {
                    continue;
                }
                String quote = text.trim();
                if (!quote.isEmpty() && text.contains(quote)) {
                    return new Quote(quote, seq);
                }
            }
            log.debug("Grounding attempt {} produced no quote, retrying", attempt);
        }
        return null;
    }

    /**
     * 接地结果。
     *
     * @param text 引用原文
     * @param seq  来源转写 seq
     */
    public record Quote(String text, long seq) {
    }
}
