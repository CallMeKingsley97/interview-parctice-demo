# Demo 实现方案 · 后端摘要

> 版本：v1.0（2026-12-03）
> 本文是后端视角的范围摘要，不再定义接口、字段、状态或帧协议。
> 唯一实现合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md)

## 1. 后端职责

后端负责会话生命周期、职位和简历文本、文件解析、计划生成与校验、槽位和追问状态机、转写落库、SpeechChannel 选择、B1/B2 降级、报告生成、引用接地和总分计算。浏览器不连接模型，Agent 调用由后端发起。

后端拥有以下业务决定：题数和槽位、题型顺序、当前 slot、这次回答是否值得追问、追问是否已满两次、澄清是否计分、何时切题、何时收尾、总分和引用正文。模型不能覆盖这些决定。值得追问指分类给出四种缺口之一，且原话是本轮定稿的连续子串。

## 2. 竖切范围

```text
创建 session
  -> 异步生成 plan
  -> READY 后允许 start
  -> opening / question / answer / clarification / follow-up
  -> closing
  -> report
```

S4 的 B1 链路必须可运行；S5 的 B2 Realtime channel 也必须有完整实现。B2 外部部署或凭据不可用时，通过 Factory 在同一 session 降级到 B1；S0 只记录人工连通性，不是 B2 代码实现门槛。

## 3. 实现模块索引

推荐模块职责如下，实际包路径见 [`demo-architecture.md`](./demo-architecture.md) 第 4 节。

其中 `AgentClient`（对 Python Agent 的内部 HTTP 客户端）与 `SpeechChannel` 系列（B1/B2 语音通道）都在 backend 内；Agent 服务只做单次模型推理，不持有业务状态。

- `DocumentController`：无状态 multipart 解析，返回文本，不保存原文件。
- `SessionController` / `PlanService`：创建、查询、Retry、start/end 和计划状态。
- `PlanValidator`：slot、hook、敏感词、字段和重试后的终态校验。
- `ConversationOrchestrator`：共用 B1/B2 的状态机；禁止写 `mode == B2` 的业务分支。
- `SpeechChannel`、`PipelineSpeechChannel`：B1 STT/TTS 包装。
- `RealtimeSpeechChannel`、`RealtimeProtocol`、`RealtimeInstructions`：B2 Realtime 实现。
- `SpeechChannelFactory`：选择模式、记录原因、同 session 降级。
- `ReportService` / `DemoReportBuilder`：过滤回答、调用评分、按 sourceSeq 截取引用、计算总分。
- `InterviewAudioHandler`：PCM 上行、TTS 下行和连接关闭。

## 4. 依赖与配置

题量、答完静音时长、文档字节/字符上限、模型超时、重试次数和 B2 开关集中配置。默认值与枚举见统一合同第 3 节，不在代码或前端再次写死。

Apache Tika 解析 PDF/DOC/DOCX/TXT/MD/HTML；文件只在内存中处理。B1 和 B2 都使用 PCM16、16kHz、单声道、40ms 帧；协议、HTTP 路由、状态和 report JSON 以统一合同为准。

## 5. 后端联调顺序

S0 环境和 B2 连通性记录 → S1 session/ticket/WS/字幕 → S2 plan 与文件解析 → S3 编排和 B1 → S4 report → S5 B2、降级和 A/B 记录。

每一步的交付和验收见 [`demo-implementation-contract.md`](./demo-implementation-contract.md) 第 12 节。任何接口或帧字段修改都必须先修改统一合同，再同步实现。

## 6. 非目标

本 demo 不实现完整五维评分、跨场进步图、职位搜索、档案编辑器、视频流上传、录音持久化或生产级鉴权。本场要做主问题进度、倒计时、回答小节汇总和定时截图分析。不要把视频流送进对话。
