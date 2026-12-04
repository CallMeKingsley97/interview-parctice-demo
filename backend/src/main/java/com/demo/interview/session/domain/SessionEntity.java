package com.demo.interview.session.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/**
 * SessionEntity interview_session 行。
 */
@TableName("interview_session")
public class SessionEntity {

    @TableId(type = IdType.INPUT)
    private String id;

    @TableField("job_title")
    private String jobTitle;

    private String company;

    @TableField("jd_text")
    private String jdText;

    @TableField("resume_text")
    private String resumeText;

    @TableField("question_types")
    private String questionTypes;

    private String language;

    @TableField("requested_speech_mode")
    private String requestedSpeechMode;

    @TableField("effective_speech_mode")
    private String effectiveSpeechMode;

    @TableField("speech_mode_reason")
    private String speechModeReason;

    @TableField("session_status")
    private String sessionStatus;

    @TableField("plan_status")
    private String planStatus;

    @TableField("report_status")
    private String reportStatus;

    @TableField("question_count")
    private Integer questionCount;

    @TableField("duration_ms")
    private Long durationMs;

    @TableField("silence_ms")
    private Integer silenceMs;

    @TableField("camera_enabled")
    private Boolean cameraEnabled;

    @TableField("config_snapshot")
    private String configSnapshot;

    @TableField("started_at")
    private OffsetDateTime startedAt;

    @TableField("ended_at")
    private OffsetDateTime endedAt;

    private Integer version;

    @TableField("created_at")
    private OffsetDateTime createdAt;

    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getJobTitle() {
        return jobTitle;
    }

    public void setJobTitle(String jobTitle) {
        this.jobTitle = jobTitle;
    }

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getJdText() {
        return jdText;
    }

    public void setJdText(String jdText) {
        this.jdText = jdText;
    }

    public String getResumeText() {
        return resumeText;
    }

    public void setResumeText(String resumeText) {
        this.resumeText = resumeText;
    }

    public String getQuestionTypes() {
        return questionTypes;
    }

    public void setQuestionTypes(String questionTypes) {
        this.questionTypes = questionTypes;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getRequestedSpeechMode() {
        return requestedSpeechMode;
    }

    public void setRequestedSpeechMode(String requestedSpeechMode) {
        this.requestedSpeechMode = requestedSpeechMode;
    }

    public String getEffectiveSpeechMode() {
        return effectiveSpeechMode;
    }

    public void setEffectiveSpeechMode(String effectiveSpeechMode) {
        this.effectiveSpeechMode = effectiveSpeechMode;
    }

    public String getSpeechModeReason() {
        return speechModeReason;
    }

    public void setSpeechModeReason(String speechModeReason) {
        this.speechModeReason = speechModeReason;
    }

    public String getSessionStatus() {
        return sessionStatus;
    }

    public void setSessionStatus(String sessionStatus) {
        this.sessionStatus = sessionStatus;
    }

    public String getPlanStatus() {
        return planStatus;
    }

    public void setPlanStatus(String planStatus) {
        this.planStatus = planStatus;
    }

    public String getReportStatus() {
        return reportStatus;
    }

    public void setReportStatus(String reportStatus) {
        this.reportStatus = reportStatus;
    }

    public Integer getQuestionCount() {
        return questionCount;
    }

    public void setQuestionCount(Integer questionCount) {
        this.questionCount = questionCount;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }

    public Integer getSilenceMs() {
        return silenceMs;
    }

    public void setSilenceMs(Integer silenceMs) {
        this.silenceMs = silenceMs;
    }

    public Boolean getCameraEnabled() {
        return cameraEnabled;
    }

    public void setCameraEnabled(Boolean cameraEnabled) {
        this.cameraEnabled = cameraEnabled;
    }

    public String getConfigSnapshot() {
        return configSnapshot;
    }

    public void setConfigSnapshot(String configSnapshot) {
        this.configSnapshot = configSnapshot;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(OffsetDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public OffsetDateTime getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(OffsetDateTime endedAt) {
        this.endedAt = endedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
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
