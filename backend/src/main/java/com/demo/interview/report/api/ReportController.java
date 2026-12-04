package com.demo.interview.report.api;

import com.demo.interview.report.api.dto.ReportEnvelope;
import com.demo.interview.report.service.ReportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ReportController 合同 5.8 查询 review，始终 200。
 */
@RestController
@RequestMapping("/api/v1/interview/sessions")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /**
     * 查询 review。
     *
     * @param sessionId 会话 ID
     * @return 报告外壳
     */
    @GetMapping("/{sessionId}/report")
    public ReportEnvelope get(@PathVariable String sessionId) {
        return reportService.get(sessionId);
    }
}
