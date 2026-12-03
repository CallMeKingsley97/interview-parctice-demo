# backend · Java 服务

Spring Boot + Maven 单模块。承担 HTTP API、两条 WebSocket、B1/B2 语音通道、会话状态机、报告生成与引用接地。

```text
src/main/java/com/demo/interview/
├── common/        # 配置、错误码、请求 ID、枚举
├── document/      # POST /documents/parse，Tika 内存解析
├── session/       # 会话创建/查询/开始/结束/Retry
├── plan/          # 异步计划生成、纯文本排槽、校验
├── agent/         # 调用 Python Agent 的唯一出口
├── conversation/  # 编排器、分类、追问、转写
├── speech/        # SpeechChannel 抽象 + b1/ + b2/ + audio/
├── realtime/      # 事件 WS、音频 WS、ticket
└── report/        # review、引用接地、小节汇总、截图
```

启动：`./mvnw spring-boot:run -Dspring-boot.run.profiles=local`（端口 8080，内网）。
合同：`docs/demo-implementation-contract.md`。目录说明：`docs/demo-architecture.md`。
