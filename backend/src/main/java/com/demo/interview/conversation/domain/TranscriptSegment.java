package com.demo.interview.conversation.domain;

import com.demo.interview.common.type.TranscriptClassification;
import com.demo.interview.common.type.TranscriptSource;

import java.time.OffsetDateTime;

/**
 * TranscriptSegment transcript_segment 行。
 *
 * <p>{@code finalSegment} 对应数据库列 {@code final}；只落库定稿转写。</p>
 */
public class TranscriptSegment {

    private Long id;
    private String sessionId;
    private long seq;
    private String turnId;
    private int roundNo;
    private Integer slotNo;
    private String speaker;
    private String text;
    private boolean finalSegment;
    private TranscriptSource source;
    private TranscriptClassification classification;
    private OffsetDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public long getSeq() {
        return seq;
    }

    public void setSeq(long seq) {
        this.seq = seq;
    }

    public String getTurnId() {
        return turnId;
    }

    public void setTurnId(String turnId) {
        this.turnId = turnId;
    }

    public int getRoundNo() {
        return roundNo;
    }

    public void setRoundNo(int roundNo) {
        this.roundNo = roundNo;
    }

    public Integer getSlotNo() {
        return slotNo;
    }

    public void setSlotNo(Integer slotNo) {
        this.slotNo = slotNo;
    }

    public String getSpeaker() {
        return speaker;
    }

    public void setSpeaker(String speaker) {
        this.speaker = speaker;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public boolean isFinalSegment() {
        return finalSegment;
    }

    public void setFinalSegment(boolean finalSegment) {
        this.finalSegment = finalSegment;
    }

    public TranscriptSource getSource() {
        return source;
    }

    public void setSource(TranscriptSource source) {
        this.source = source;
    }

    public TranscriptClassification getClassification() {
        return classification;
    }

    public void setClassification(TranscriptClassification classification) {
        this.classification = classification;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
