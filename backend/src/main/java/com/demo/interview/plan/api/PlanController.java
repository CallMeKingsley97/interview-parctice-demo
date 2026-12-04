package com.demo.interview.plan.api;

import com.demo.interview.plan.api.dto.PlanRetryResponse;
import com.demo.interview.plan.service.PlanService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * PlanController 合同 5.5 Retry 计划接口。
 */
@RestController
@RequestMapping("/api/v1/interview/sessions")
public class PlanController {

    private final PlanService planService;

    public PlanController(PlanService planService) {
        this.planService = planService;
    }

    /**
     * Retry 计划。
     *
     * @param sessionId 会话 ID
     * @return 202 计划状态
     */
    @PostMapping("/{sessionId}/plan/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PlanRetryResponse retry(@PathVariable String sessionId) {
        planService.retry(sessionId);
        return new PlanRetryResponse(sessionId, "GENERATING");
    }
}
