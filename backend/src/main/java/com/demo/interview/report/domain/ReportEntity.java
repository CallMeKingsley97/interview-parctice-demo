package com.demo.interview.report.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * ReportEntity interview_report 行。
 */
public class ReportEntity {

    private Long id;
    private String sessionId;
    private String status;
    private String headline;
    private String headlineZh;
    private String summary;
    private String summaryZh;
    private BigDecimal overallScore;
    private Integer maxScore;
    private String dimensions;
    private String moves;
    private String reframes;
    private String workedWell;
    private String sectionRollup;
    private String sectionRollupZh;
    private String cameraSummary;
    private String cameraSummaryZh;
    private String speechMode;
    private String speechModeReason;
    private String transcriptSource;
    private String errorMessage;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getHeadline() {
        return headline;
    }

    public void setHeadline(String headline) {
        this.headline = headline;
    }

    public String getHeadlineZh() {
        return headlineZh;
    }

    public void setHeadlineZh(String headlineZh) {
        this.headlineZh = headlineZh;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getSummaryZh() {
        return summaryZh;
    }

    public void setSummaryZh(String summaryZh) {
        this.summaryZh = summaryZh;
    }

    public BigDecimal getOverallScore() {
        return overallScore;
    }

    public void setOverallScore(BigDecimal overallScore) {
        this.overallScore = overallScore;
    }

    public Integer getMaxScore() {
        return maxScore;
    }

    public void setMaxScore(Integer maxScore) {
        this.maxScore = maxScore;
    }

    public String getDimensions() {
        return dimensions;
    }

    public void setDimensions(String dimensions) {
        this.dimensions = dimensions;
    }

    public String getMoves() {
        return moves;
    }

    public void setMoves(String moves) {
        this.moves = moves;
    }

    public String getReframes() {
        return reframes;
    }

    public void setReframes(String reframes) {
        this.reframes = reframes;
    }

    public String getWorkedWell() {
        return workedWell;
    }

    public void setWorkedWell(String workedWell) {
        this.workedWell = workedWell;
    }

    public String getSectionRollup() {
        return sectionRollup;
    }

    public void setSectionRollup(String sectionRollup) {
        this.sectionRollup = sectionRollup;
    }

    public String getSectionRollupZh() {
        return sectionRollupZh;
    }

    public void setSectionRollupZh(String sectionRollupZh) {
        this.sectionRollupZh = sectionRollupZh;
    }

    public String getCameraSummary() {
        return cameraSummary;
    }

    public void setCameraSummary(String cameraSummary) {
        this.cameraSummary = cameraSummary;
    }

    public String getCameraSummaryZh() {
        return cameraSummaryZh;
    }

    public void setCameraSummaryZh(String cameraSummaryZh) {
        this.cameraSummaryZh = cameraSummaryZh;
    }

    public String getSpeechMode() {
        return speechMode;
    }

    public void setSpeechMode(String speechMode) {
        this.speechMode = speechMode;
    }

    public String getSpeechModeReason() {
        return speechModeReason;
    }

    public void setSpeechModeReason(String speechModeReason) {
        this.speechModeReason = speechModeReason;
    }

    public String getTranscriptSource() {
        return transcriptSource;
    }

    public void setTranscriptSource(String transcriptSource) {
        this.transcriptSource = transcriptSource;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
