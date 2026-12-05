package com.demo.interview.report.service;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.config.ModelProfiles;
import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.common.type.SessionStatus;
import com.demo.interview.report.domain.SnapshotEntity;
import com.demo.interview.report.repository.SnapshotMapper;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * SnapshotService 校验并接收截图，后台异步分析；分析失败不阻塞面试。
 */
@Service
public class SnapshotService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotService.class);

    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 0x50, 0x4E, 0x47,
            (byte) 0x0D, (byte) 0x0A, (byte) 0x1A, (byte) 0x0A};
    private static final String MIME_JPEG = "image/jpeg";
    private static final String MIME_PNG = "image/png";

    private final SnapshotMapper snapshotMapper;
    private final SessionMapper sessionMapper;
    private final AgentClient agentClient;
    private final InterviewProperties properties;
    private final Executor reportExecutor;

    public SnapshotService(SnapshotMapper snapshotMapper,
                           SessionMapper sessionMapper,
                           AgentClient agentClient,
                           InterviewProperties properties,
                           @Qualifier("reportExecutor") Executor reportExecutor) {
        this.snapshotMapper = snapshotMapper;
        this.sessionMapper = sessionMapper;
        this.agentClient = agentClient;
        this.properties = properties;
        this.reportExecutor = reportExecutor;
    }

    /**
     * 接收截图。重复 minuteMark 幂等保留首次结果。
     *
     * @param sessionId  会话 ID
     * @param minuteMark 分钟点
     * @param data       图片字节
     */
    public void upload(String sessionId, int minuteMark, byte[] data) {
        SessionEntity session = sessionMapper.findById(sessionId);
        if (session == null) {
            throw new ApiException(ErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId);
        }
        if (!Boolean.TRUE.equals(session.getCameraEnabled())) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "Camera is disabled for this session");
        }
        if (!SessionStatus.IN_PROGRESS.name().equals(session.getSessionStatus())) {
            throw new ApiException(ErrorCode.SESSION_NOT_ACTIVE, "Session is not active");
        }
        if (!properties.camera().snapshotMinutes().contains(minuteMark)) {
            throw new ApiException(ErrorCode.INVALID_ARGUMENT, "Unsupported minuteMark: " + minuteMark);
        }
        if (data == null || data.length == 0) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Snapshot is empty");
        }
        if (data.length > properties.camera().maxSnapshotBytes()) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE, "Snapshot exceeds the configured maximum size");
        }
        String mimeType = detectMimeType(data);
        if (snapshotMapper.findByMinute(sessionId, minuteMark) != null) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();
        SnapshotEntity entity = new SnapshotEntity();
        entity.setSessionId(sessionId);
        entity.setMinuteMark(minuteMark);
        entity.setMimeType(mimeType);
        entity.setImageData(data);
        entity.setAnalysisText(null);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            snapshotMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            log.debug("Snapshot already stored, sessionId={}, minuteMark={}", sessionId, minuteMark);
            return;
        }
        submitAnalysis(sessionId, minuteMark, mimeType, data);
    }

    /**
     * 列出本场截图（不含图片字节），按 minuteMark 升序。
     *
     * @param sessionId 会话 ID
     * @return 截图列表
     */
    public List<SnapshotEntity> listBySession(String sessionId) {
        return snapshotMapper.listBySession(sessionId);
    }

    private void submitAnalysis(String sessionId, int minuteMark, String mimeType, byte[] data) {
        try {
            reportExecutor.execute(() -> analyze(sessionId, minuteMark, mimeType, data));
        } catch (RejectedExecutionException ex) {
            log.warn("Snapshot analysis queue rejected, sessionId={}, minuteMark={}", sessionId, minuteMark);
        }
    }

    private void analyze(String sessionId, int minuteMark, String mimeType, byte[] data) {
        try {
            String base64 = Base64.getEncoder().encodeToString(data);
            AgentDtos.SnapshotResponse response = agentClient.analyzeSnapshot(
                    new AgentDtos.SnapshotRequest(minuteMark, mimeType, base64), textModel(sessionId));
            if (response == null || response.text() == null || response.text().isBlank()) {
                return;
            }
            snapshotMapper.updateAnalysis(sessionId, minuteMark, response.text().trim(), OffsetDateTime.now());
        } catch (RuntimeException ex) {
            log.warn("Snapshot analysis failed, keeping empty. sessionId={}, minuteMark={}",
                    sessionId, minuteMark, ex);
        }
    }

    private static String detectMimeType(byte[] data) {
        if (startsWith(data, PNG_MAGIC)) {
            return MIME_PNG;
        }
        if (startsWith(data, JPEG_MAGIC)) {
            return MIME_JPEG;
        }
        throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Only JPEG or PNG snapshots are accepted");
    }

    private static boolean startsWith(byte[] data, byte[] magic) {
        if (data.length < magic.length) {
            return false;
        }
        for (int index = 0; index < magic.length; index++) {
            if (data[index] != magic[index]) {
                return false;
            }
        }
        return true;
    }

    private String textModel(String sessionId) {
        SessionEntity session = sessionMapper.findById(sessionId);
        return ModelProfiles.textModel(session == null ? null : session.getConfigSnapshot());
    }
}
