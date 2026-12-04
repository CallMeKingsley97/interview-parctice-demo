package com.demo.interview.session.service;

import com.demo.interview.session.api.dto.SessionViewResponse;
import com.demo.interview.session.domain.SessionEntity;
import org.springframework.stereotype.Component;

/**
 * SessionViewAssembler 将会话行转换为合同 5.4 视图。
 */
@Component
public class SessionViewAssembler {

    /**
     * 组装视图。
     *
     * @param session 会话行
     * @return 视图
     */
    public SessionViewResponse toView(SessionEntity session) {
        return new SessionViewResponse(
                session.getId(),
                session.getJobTitle(),
                session.getCompany(),
                session.getSessionStatus(),
                session.getPlanStatus(),
                session.getReportStatus(),
                session.getEffectiveSpeechMode(),
                session.getSpeechModeReason(),
                session.getQuestionCount() == null ? 0 : session.getQuestionCount(),
                session.getCreatedAt(),
                session.getUpdatedAt());
    }
}
