package com.demo.interview.session.api;

import com.demo.interview.session.api.dto.CreateSessionRequest;
import com.demo.interview.session.api.dto.CreateSessionResponse;
import com.demo.interview.session.api.dto.EndInterviewResponse;
import com.demo.interview.session.api.dto.SessionViewResponse;
import com.demo.interview.session.api.dto.StartInterviewResponse;
import com.demo.interview.session.service.SessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * SessionController 合同 5.3、5.4、5.6、5.7 会话接口。
 */
@RestController
@RequestMapping("/api/v1/interview/sessions")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    /**
     * 创建会话。
     *
     * @param request 创建请求
     * @return 201 创建响应
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateSessionResponse create(@Valid @RequestBody CreateSessionRequest request) {
        return sessionService.create(request);
    }

    /**
     * 查询会话。
     *
     * @param sessionId 会话 ID
     * @return 会话视图
     */
    @GetMapping("/{sessionId}")
    public SessionViewResponse get(@PathVariable String sessionId) {
        return sessionService.get(sessionId);
    }

    /**
     * 开始面试。
     *
     * @param sessionId 会话 ID
     * @return 开始响应
     */
    @PostMapping("/{sessionId}/start")
    public StartInterviewResponse start(@PathVariable String sessionId) {
        return sessionService.start(sessionId);
    }

    /**
     * 结束面试。
     *
     * @param sessionId 会话 ID
     * @return 202 结束响应
     */
    @PostMapping("/{sessionId}/end")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EndInterviewResponse end(@PathVariable String sessionId) {
        return sessionService.end(sessionId);
    }
}
