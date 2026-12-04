# 基础联调问题

> 日期：2026-12-04
> 范围：frontend `:5173`、backend `:8080`、agent `:8000`
> 做法：只联调，不改业务代码。模型密钥为空，语音通道未接 Azure。

前端经 Vite 代理可以创建会话、解析文档、查询会话，并连上后端事件 WebSocket。无效 JD 会停在 `INVALID_JOB`，且不会调用 Agent。有效 JD 创建会话后，计划立刻变成 `FAILED`，检查页显示 `Agent returned HTTP 404`，开始按钮保持禁用。Retry 会再次打到同一个不存在的路径。

下面四条会挡住「生成计划 → 对话 → 小节 / 评分」。

---

## 1. 后端调用的 Agent 路径不存在

**严重度：高。有效 JD 的计划无法生成。**

合同第 7 节和 `AgentClient` 固定为：

| 任务 | 后端实际请求 |
|---|---|
| 写计划 | `POST /internal/v1/plan` |
| 分类 | `POST /internal/v1/classify` |
| 澄清 | `POST /internal/v1/clarify` |
| 追问 | `POST /internal/v1/follow-up` |
| 回答小节 | `POST /internal/v1/section-summary` |
| 截图分析 | `POST /internal/v1/snapshot-analysis` |
| 小节汇总 | `POST /internal/v1/section-rollup` |
| 评分 | `POST /internal/v1/report` |

Agent 实际注册的是另一套：

| 任务 | Agent 实际路由 |
|---|---|
| 写计划 | `POST /v1/plan` |
| 分类 | `POST /v1/dialogue/classify` |
| 澄清 | `POST /v1/dialogue/clarify` |
| 追问 | `POST /v1/dialogue/follow-up` |
| 回答小节 | `POST /v1/summary/section` |
| 截图分析 | `POST /v1/summary/snapshot` |
| 小节汇总 | `POST /v1/summary/rollup` |
| 评分 | `POST /v1/report` |

`agent/README.md` 与上面这套 Agent 路由一致，和合同不一致。

实测：

- 后端创建有效会话后，Agent 访问日志是 `POST /internal/v1/plan` → `404`。
- 计划表错误信息为 `Agent returned HTTP 404`。404 被当成不可重试，所以没有走「首次 + 3 次」。
- 检查页原文展示了这句内部错误，并显示「题目没有准备好。」
- 同一请求体打到 `POST /v1/plan` 时，请求被接受，因未配置模型返回 `503 MODEL_UNAVAILABLE`。

---

## 2. 四条任务的请求字段对不上

**严重度：高。路径对齐之后，澄清、追问、小节、截图仍会 400。**

`contracts/agent/v1/*.request.json` 与 Agent 的 pydantic 模型一致。后端 `AgentDtos` 发出的 JSON 在这四条上缺必填字段。用后端实际会发出的 JSON 直接打 Agent 现有路由：

| 任务 | 后端字段 | Agent / schema 要求 | 实测 |
|---|---|---|---|
| 澄清 | `answerText` | `finalText` | `400`，缺 `finalText` |
| 追问 | `answerText` | `finalText` | `400`，缺 `finalText` |
| 回答小节 | `answerText` 字符串 | `answers: [{seq, text}]` | `400`，缺 `answers` |
| 截图分析 | `mimeType` | `mediaType`（`image/jpeg` 或 `image/png`） | `400`，缺 `mediaType` |

把字段改成 schema 要求后再打同一路由，请求通过校验，返回 `503 MODEL_UNAVAILABLE`。

这四条之外，写计划、分类、小节汇总、评分的后端 JSON 能通过 Agent 校验。多出来的 `jobTitle`、`company`、`turnId`、`slotNo`、`strengths`、`gaps` 被 `extra=ignore` 丢掉，不导致 400。

---

## 3. 后端读超时短于 Agent 的模型超时

**严重度：高。配上模型之后，计划、分类、澄清、追问仍会在模型返回前被后端掐断。**

本次没有模型密钥，404 和 `MODEL_UNAVAILABLE` 都立刻返回，没有真正等到超时。两边默认值已经对不上：

| 调用 | 后端读超时 | Agent 单次模型超时 |
|---|---:|---:|
| 写计划 | `interview.plan.timeout-ms` = 3000 | `AGENT_LLM_TIMEOUT_SECONDS` = 60 |
| 分类 / 澄清 / 追问 | `interview.agent.dialogue-read-timeout-ms` = 3000 | 60 |
| 小节 / 截图 / 汇总 | `interview.agent.summary-read-timeout-ms` = 8000 | 60 |
| 评分 | `interview.agent.report-read-timeout-ms` = 15000 | 60 |

合同把 3000ms 标成可调的网络预算。按现在的默认值，一次正常模型调用来不及完成。

---

## 4. 后端到 Agent 的 HTTP/2 升级被拒绝

**严重度：低。当前请求仍能落到 HTTP/1.1 并收到响应。**

`AgentClient` 使用 JDK `HttpClient`，默认尝试 HTTP/2。每次后端调用 Agent 时，Agent 日志都先出现：

```text
WARNING: Unsupported upgrade request.
WARNING: No supported WebSocket library detected.
```

随后才是对应的 `POST` 访问日志。用普通 HTTP/1.1 客户端直接打 Agent 时没有这条警告。升级失败后请求仍以 HTTP/1.1 完成，所以它不是这次 404 的原因，但每次调用多一次失败的升级。
