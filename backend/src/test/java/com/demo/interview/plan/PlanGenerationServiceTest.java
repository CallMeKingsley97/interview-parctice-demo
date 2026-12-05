package com.demo.interview.plan;

import com.demo.interview.agent.AgentClient;
import com.demo.interview.agent.AgentDtos;
import com.demo.interview.agent.AgentException;
import com.demo.interview.common.config.InterviewProperties;
import com.demo.interview.common.type.PlanStatus;
import com.demo.interview.plan.domain.PlanEntity;
import com.demo.interview.plan.repository.PlanMapper;
import com.demo.interview.plan.service.JdSanitizer;
import com.demo.interview.plan.service.PlanGenerationService;
import com.demo.interview.plan.service.PlanService;
import com.demo.interview.session.domain.SessionEntity;
import com.demo.interview.session.repository.SessionMapper;
import com.demo.interview.support.TestProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

import java.util.concurrent.Executor;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CR-003 回归：PlanGenerationService 统一执行「首次+3」，AgentClient.plan 单次调用，
 * 总尝试次数严格为 4；不可重试错误立即停止；JD 无效不调用 Agent。
 */
class PlanGenerationServiceTest {

    private SessionMapper sessionMapper;
    private PlanMapper planMapper;
    private PlanService planService;
    private AgentClient agentClient;
    private PlanGenerationService service;
    private SessionEntity session;

    private final Executor directExecutor = Runnable::run;

    @BeforeEach
    void setUp() {
        InterviewProperties props = TestProperties.defaults(); // plan.maxRetries=3
        sessionMapper = Mockito.mock(SessionMapper.class);
        planMapper = Mockito.mock(PlanMapper.class);
        planService = Mockito.mock(PlanService.class);
        agentClient = Mockito.mock(AgentClient.class);
        JdSanitizer sanitizer = Mockito.mock(JdSanitizer.class);
        when(sanitizer.hasRoleOrSkill(anyString())).thenReturn(true);

        service = new PlanGenerationService(planMapper, sessionMapper, planService, sanitizer,
                agentClient, props, directExecutor, Mockito.mock(ApplicationEventPublisher.class));

        session = new SessionEntity();
        session.setId("ses_1");
        session.setJobTitle("Data Engineer");
        session.setJdText("Responsibilities\nBuild pipelines\nOwn quality");
        session.setQuestionTypes("BEHAVIOURAL,TECHNICAL");
        session.setLanguage("en-US");
        when(sessionMapper.findById("ses_1")).thenReturn(session);

        PlanEntity plan = new PlanEntity();
        plan.setSessionId("ses_1");
        plan.setPlanVersion(1);
        plan.setStatus(PlanStatus.GENERATING.name());
        when(planMapper.findByVersion("ses_1", 1)).thenReturn(plan);
    }

    @Test
    void retryableFailuresAreAttemptedExactlyFourTimes() {
        when(agentClient.plan(any(), any())).thenThrow(new AgentException("plan", "timeout", true, true));

        service.generate("ses_1", 1);

        verify(agentClient, times(4)).plan(any(), any());
        // 全部失败后计划置 FAILED。
        verify(planMapper).casStatus(eq("ses_1"), eq(1), eq("GENERATING"), eq("FAILED"),
                eq("PLAN_FAILED"), anyString(), any());
        verify(sessionMapper).updatePlanStatus(eq("ses_1"), eq("FAILED"), any());
    }

    @Test
    void nonRetryableFailureStopsImmediately() {
        when(agentClient.plan(any(), any())).thenThrow(new AgentException("plan", "invalid job", false, false));

        service.generate("ses_1", 1);

        verify(agentClient, times(1)).plan(any(), any());
        verify(planMapper).casStatus(eq("ses_1"), eq(1), eq("GENERATING"), eq("FAILED"),
                eq("PLAN_FAILED"), anyString(), any());
    }

    @Test
    void validationFailureRetriesAndThenFails() {
        AgentDtos.PlanResponse invalid = new AgentDtos.PlanResponse("Senior", "", "", null, java.util.List.of());
        when(agentClient.plan(any(), any())).thenReturn(invalid);
        when(planService.applyPlan(anyString(), any(), any(), any())).thenReturn(false);

        service.generate("ses_1", 1);

        // 校验失败也计入 4 次尝试（与 CR-003 口径一致）。
        verify(agentClient, times(4)).plan(any(), any());
        verify(planService, times(4)).applyPlan(anyString(), any(), any(), any());
    }

    @Test
    void successfulFirstAttemptStopsRetrying() {
        when(agentClient.plan(any(), any())).thenReturn(validResponse());
        when(planService.applyPlan(anyString(), any(), any(), any())).thenReturn(true);

        service.generate("ses_1", 1);

        verify(agentClient, times(1)).plan(any(), any());
        verify(planService, times(1)).applyPlan(anyString(), any(), any(), any());
        verify(planMapper, never()).casStatus(anyString(), anyInt(), anyString(), anyString(),
                anyString(), any(), any());
    }

    @Test
    void invalidJdSkipsAgentEntirely() {
        JdSanitizer sanitizer = Mockito.mock(JdSanitizer.class);
        when(sanitizer.hasRoleOrSkill(anyString())).thenReturn(false);
        PlanGenerationService invalidService = new PlanGenerationService(planMapper, sessionMapper,
                planService, sanitizer, agentClient, TestProperties.defaults(), directExecutor,
                Mockito.mock(ApplicationEventPublisher.class));

        invalidService.generate("ses_1", 1);

        verify(agentClient, never()).plan(any(), any());
        verify(planMapper).casStatus(eq("ses_1"), eq(1), eq("GENERATING"), eq("INVALID_JOB"),
                eq("INVALID_JOB"), anyString(), any());
    }

    @Test
    void abortedSessionStopsFurtherAttempts() {
        session.setSessionStatus("CREATED");
        when(agentClient.plan(any(), any())).thenAnswer(invocation -> {
            session.setSessionStatus("ABORTED");
            throw new AgentException("plan", "timeout", true, true);
        });

        service.generate("ses_1", 1);

        verify(agentClient, times(1)).plan(any(), any());
        verify(planMapper, never()).casStatus(anyString(), anyInt(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void missingRowsSkipGeneration() {
        when(planMapper.findByVersion("ses_1", 1)).thenReturn(null);

        service.generate("ses_1", 1);

        verify(agentClient, never()).plan(any(), any());
    }

    private static AgentDtos.PlanResponse validResponse() {
        return new AgentDtos.PlanResponse("Senior", "Brief", "Role",
                new AgentDtos.FitSummary(java.util.List.of(), java.util.List.of()),
                java.util.List.of());
    }
}
