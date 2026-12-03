# agent · Python 模型服务

FastAPI，无状态，仅内网被 backend 调用。不写库、不重试、不判断业务终态。

```text
app/
├── main.py        # 路由注册、requestId、统一错误体
├── config.py      # 模型名、超时、并发
├── api/routes/    # health / plan / dialogue / summary / report
├── schemas/       # pydantic，合同第 7 节镜像
├── prompts/       # 8 份提示词的唯一存放处
├── services/      # 每任务一个纯函数
└── llm/           # JSON mode、超时、结构化错误
```

启动：`uv run uvicorn app.main:app --port 8000`（内网）。
`tests/contract/` 用 `contracts/agent/v1` 校验输出形状；Java 侧 DTO 测试用同一份 schema。
职责边界见 `docs/demo-architecture.md` 第 2.1 节。
