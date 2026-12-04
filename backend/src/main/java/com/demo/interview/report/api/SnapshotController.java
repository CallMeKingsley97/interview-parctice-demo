package com.demo.interview.report.api;

import com.demo.interview.common.error.ApiException;
import com.demo.interview.common.error.ErrorCode;
import com.demo.interview.report.service.SnapshotService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * SnapshotController 合同 5.9 上传截图，202 空体。
 */
@RestController
@RequestMapping("/api/v1/interview/sessions")
public class SnapshotController {

    private final SnapshotService snapshotService;

    public SnapshotController(SnapshotService snapshotService) {
        this.snapshotService = snapshotService;
    }

    /**
     * 上传截图，分析在后台进行。
     *
     * @param sessionId  会话 ID
     * @param minuteMark 分钟点
     * @param file       JPEG 或 PNG
     */
    @PostMapping("/{sessionId}/snapshots")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void upload(@PathVariable String sessionId,
                       @RequestParam("minuteMark") int minuteMark,
                       @RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Snapshot is empty");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE, "Failed to read snapshot", ex);
        }
        snapshotService.upload(sessionId, minuteMark, data);
    }
}
