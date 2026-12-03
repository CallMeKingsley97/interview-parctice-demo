# interview-parctice-demo

英文模拟面试 demo：录入 JD 与简历 → 生成计划 → 一场英文语音面试 → 简化 review。

## 三端

| 目录 | 技术栈 | 职责 | 端口 |
|---|---|---|---:|
| `frontend/` | React + Vite + TS | 四屏页面、浏览器音频采集与播放 | 9090（nginx）/ 5173（dev） |
| `backend/` | Java + Spring Boot + Maven | 唯一业务入口：API、WS、语音通道、状态机、报告 | 8080 |
| `agent/` | Python + FastAPI | 单次模型推理，无状态 | 8000（仅内网） |

浏览器只连接 backend。语音通道在 Java 内；Python 只接受 backend 调用。

## 文档

- 唯一实现合同：`docs/demo-implementation-contract.md`
- 工程目录与部署拓扑：`docs/demo-architecture.md`
- 业务流程：`docs/demo-business-flow.md`
- 文档遗留问题：`issues/demo-docs-issues.md`

## 开发

```bash
make dev-agent      # uvicorn :8000
make dev-backend    # spring-boot:run :8080
make dev-web        # vite dev :5173
make up             # compose: nginx :9090 + backend + agent + db
```

环境变量见 `.env.example`。
