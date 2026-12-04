package com.demo.interview.support;

import com.github.tomakehurst.wiremock.WireMockServer;

/**
 * SharedAgent 进程内单例 WireMock：所有集成测试共用同一地址，
 * 让 Spring 上下文缓存键保持一致（{@code @DynamicPropertySource} 的端口不变）。
 *
 * <p>不在单个测试类结束时关闭；JVM 退出时随 surefire fork 回收。</p>
 */
public final class SharedAgent {

    private static final WireMockServer SERVER = StubAgent.start();

    private SharedAgent() {
    }

    /**
     * 共享 WireMock 实例。
     *
     * @return 服务
     */
    public static WireMockServer server() {
        return SERVER;
    }

    /**
     * 共享 WireMock 端口。
     *
     * @return 端口
     */
    public static int port() {
        return SERVER.port();
    }
}
