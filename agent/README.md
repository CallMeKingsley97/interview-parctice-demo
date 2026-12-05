# agent · Python 模型服务

FastAPI，无状态，仅内网被 backend 调用。不写库、不重试、不判断业务终态。识别和合成留在 Java 的 B1/B2 通道，不经过本服务。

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

## 路由

| 方法 | 路径 | 任务 |
|---|---|---|
| GET | `/healthz` | 健康检查 |
| POST | `/internal/v1/plan` | 写计划 |
| POST | `/internal/v1/classify` | 分类 |
| POST | `/internal/v1/clarify` | 澄清 |
| POST | `/internal/v1/follow-up` | 追问 |
| POST | `/internal/v1/section-summary` | 回答小节 |
| POST | `/internal/v1/snapshot-analysis` | 截图分析 |
| POST | `/internal/v1/section-rollup` | 小节汇总 |
| POST | `/internal/v1/report` | 简化评分 |

成功响应的 JSON 就是合同第 7 节的任务输出，并带 `X-Request-Id`。失败响应：

```json
{
  "requestId": "req_...",
  "error": { "code": "INVALID_MODEL_OUTPUT", "message": "...", "retryable": true, "details": {} }
}
```

`INVALID_ARGUMENT` 不可重试。`MODEL_TIMEOUT`、`INVALID_MODEL_OUTPUT`、`MODEL_UNAVAILABLE`、`INTERNAL_ERROR` 可重试，但本服务只调用模型一次。

## 配置

业务题量、静音和重试次数不在这里。只配置模型传输。复制 `.env.example` 为 `.env` 后填写，启动时会读取 `agent/.env`，与当前工作目录无关。文件不存在则沿用默认值。进程里已经导出的同名变量优先于 `.env`。

| 变量 | 默认 | 说明 |
|---|---|---|
| `AGENT_LLM_PROVIDER` | `openai` | `openai` 或 `azure` |
| `AGENT_LLM_BASE_URL` | `https://api.openai.com/v1` | Azure v1 填到 `/openai/v1`；旧接口填资源根地址 |
| `AGENT_LLM_API_KEY` | 空 | 空则调用返回 `MODEL_UNAVAILABLE` |
| `AGENT_LLM_MODEL` | 空 | Azure 时是 deployment 名 |
| `AGENT_LLM_API_VERSION` | `2024-10-21` | 仅 Azure |
| `AGENT_LLM_TIMEOUT_PLAN_SECONDS` | `30` | 写计划。短于后端 `interview.plan.timeout-ms`（32000） |
| `AGENT_LLM_TIMEOUT_DIALOGUE_SECONDS` | `10.5` | 分类、澄清、追问。短于 `dialogue-read-timeout-ms`（12000） |
| `AGENT_LLM_TIMEOUT_SUMMARY_SECONDS` | `13.5` | 小节、截图、汇总。短于 `summary-read-timeout-ms`（15000） |
| `AGENT_LLM_TIMEOUT_REPORT_SECONDS` | `23` | 评分。短于 `report-read-timeout-ms`（25000） |
| `AGENT_LLM_MAX_CONCURRENCY` | `4` | 同时在飞的模型调用数 |
| `AGENT_LLM_TEMPERATURE` | `0` | 设为空字符串则不传 temperature |

## 启动

```bash
uv run uvicorn app.main:app --port 8000
uv run pytest
```

`tests/contract/` 用 `contracts/agent/v1` 校验输出形状；Java 侧 DTO 测试用同一份 schema。
职责边界见 `docs/demo-architecture.md` 第 2.1 节。
