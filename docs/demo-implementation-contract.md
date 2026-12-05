# Demo 统一实现合同：前端、后端与 Agent

> 版本：v1.7（2026-12-04）
> 状态：唯一实现真相（implementation contract）
> 适用范围：模拟面试 demo 的前端、Java 后端、Agent 调用与联调
>
> 本文替代 `demo-implementation-plan.md`、`demo-agent-implementation-plan.md`、`demo-frontend-implementation-plan.md`、`demo-handoff.md` 中的接口、字段、状态和流程定义。四份旧文档只保留职责摘要与本文链接，不得重新定义协议。

## 1. 阅读规则与目标

三端实现时只按本文决定以下内容：

- 哪一端拥有业务决定和数据；
- HTTP 路由、请求/响应、错误码和幂等行为；
- 事件 WebSocket、音频 WebSocket、帧字段和时序；
- 会话、计划、面试、报告的状态转移；
- Agent 调用输入输出、校验、重试和兜底；
- B1/B2 的通道边界、实现责任和降级行为；
- review 的 JSON 形状、引用接地和空回答行为。

本文中的“必须”是实现约束；“默认”是可配置的 demo 初始值；“人工验证”不等于代码实现门槛。

### 1.1 Demo 成功标准

从录入页开始，用户可以完成：

1. 输入职位和可选简历，或上传文件解析后修改文本；
2. 后端异步生成计划，页面能看到计划状态；
3. 通过浏览器麦克风检查后开始英文语音面试；
4. 页面看到面试官文字、候选人临时/定稿转写和听/处理/说三态；
5. 后端自动处理澄清、按缺口判断的最多两次追问和切题，不提供手动下一题；
6. 结束后得到一份可读的简化 review。

S4 的 B1 链路和 S5 的 B2 链路都必须有代码实现。B2 的 Azure/Realtime 环境是否连通由人工测试决定，不得据此删除 B2 类、协议和降级逻辑。

### 1.2 明确不做

本 demo 不实现完整 VCC-1170 五维评分、近四场进步图、百分位、职位搜索、职业档案编辑器、Written 面试、题库、录音持久化、生产鉴权和内容安全体系。不上传视频流，视频不进入对话。合同中的字段不得为五维、社区百分位或跨场进步图预留前端必渲染分支。本场要做的是：右下角预览可放大、题号与阶段进度、会话倒计时、按主问题槽写小节并在结束时只展示汇总，以及摄像头开启时按时刻上传截图。

## 2. 三端边界与所有权

| 领域 | 后端 | 前端 | Agent/模型 |
|---|---|---|---|
| 职位/简历 | 接收文本、解析文件、保存本场文本 | 输入、上传、编辑解析结果 | 仅在生成计划时读取本场文本 |
| 题槽与顺序 | 生成槽位、题型、focus、题数、推进 | 展示当前题，不自行排题 | 只能填后端提供的问句和 hook |
| 计划状态 | 生成、校验、重试、终态 | 显示状态，控制开始按钮 | 返回计划内容，不决定状态 |
| 追问与澄清 | 分类后按缺口和原话子串决定是否追问；硬限制 2 次 | 显示服务端文本 | 分类给出追问判断；只在被点名时生成一句澄清或追问 |
| 语音 | 选择 SpeechChannel、收发音频、落转写、降级 | 采集 PCM、播放下行、B1 本地打断 | B1/B2 负责识别和合成实现 |
| report | 过滤回答、接地引用、计算总分、落库 | 按数组渲染，不二次计算 | 生成文字、维度分、sourceSeqs |
| 模式 | 保存 requested/effective/reason，决定降级 | 显示服务端最终模式 | 不决定是否切换业务状态 |

浏览器永远只连接后端，不持有模型地址、提示词或模型凭据。Agent 实现为独立的 Python 服务，部署在内网，只接受后端调用；以下 HTTP/JSON/事件合同不因拆分而改变。后端仍是唯一业务决策方与唯一数据库写入方。工程目录见 [`demo-architecture.md`](./demo-architecture.md)。

## 3. 术语、枚举与配置

### 3.1 枚举

```text
QuestionType = INTRODUCTORY | BEHAVIOURAL | TECHNICAL
SpeechMode = B1 | B2
PlanStatus = GENERATING | READY | FAILED | INVALID_JOB
SessionStatus = CREATED | IN_PROGRESS | ENDING | COMPLETED | ABORTED | FAILED
ReportStatus = NONE | GENERATING | READY | EMPTY | FAILED
AiState = LISTENING | THINKING | SPEAKING | ENDING
TurnKind = OPENING | QUESTION | FOLLOW_UP | CLARIFICATION | CLOSING
TranscriptSource = B1_ASR | B2_REALTIME_MODEL
TranscriptClassification = ANSWER | CLARIFICATION
FollowDecision = FOLLOW | NEXT
FollowGap = ACTION | OUTCOME | EXAMPLE | OFF_TARGET | NONE

DocumentParseStatus = SUCCESS | FAILED
```

### 3.2 集中配置

配置名可映射到项目的配置系统，但语义和默认值保持一致：

| 配置 | 默认值 | 是否 demo 验收固定值 |
|---|---:|---|
| `interview.plan.min-questions` | `6` | 否；初始题数下限。页面用服务端给出的 `totalSlots`，不得写死 |
| `interview.plan.question-seconds` | `90` | 否；用来算初始题数。15 分钟得到 10 道 |
| `interview.plan.min-question-seconds` | `40` | 否；用来算含续题的上限。15 分钟得到 22 道 |
| `interview.answer.silence-ms` | `5000` | 否；实际值写入本场诊断信息 |
| `interview.plan.timeout-ms` | `47000` | 是超时行为；具体网络预算可调 |
| `interview.plan.max-retries` | `3` | 是；表示首次调用失败后最多重试三次 |
| `interview.document.max-bytes` | `5242880` | 否；上传超限必须拒绝 |
| `interview.document.max-chars` | `20000` | 否；解析结果超限返回 `truncated=true` |
| `interview.speech.default-mode` | `B1` | 否；响应回显实际模式 |
| `interview.speech.allow-client-override` | `true` | 否；关闭后忽略请求中的模式 |
| `interview.speech.b2-enabled` | `true` | **是**；B2 实现必须存在，开关只控制是否尝试连接 |
| `interview.report.max-grounding-retries` | `1` | 是；引用接地失败后最多再生成一次 |
| `interview.session.duration-ms` | `900000` | 否；一场最长 15 分钟。右上角倒计时用，到 0 不自动切题、不自动结束 |
| `interview.camera.snapshot-minutes` | `5,10,15` | 否；只在摄像头仍开着且会话仍在进行时各截一张。15 分钟整场里通常只有第 5、10 分钟；第 15 分钟仅在正好走到结束前仍开着摄像头时拍摄 |
| ticket TTL | `5 min` | 否；过期必须重新创建连接票据 |

初始题数、`silence-ms`、`duration-ms`、`max-chars` 都是配置，不是页面常量，也不是产品完整 story 的固定 AC。15 分钟对应初始 10 道主问题，含续题最多 22 道；追问不增加这个数。续题后 `questionCount` 和 `totalSlots` 改成已经排出的槽数。

## 4. 总体链路和状态机

### 4.1 创建到结束

```text
POST /sessions
  -> SessionStatus=CREATED, PlanStatus=GENERATING
  -> 后台 PlanService
     -> INVALID_JOB（不调用模型）
     -> 或 Agent + schema 校验（首次 + 最多 3 次重试）
        -> READY
        -> FAILED（等待 Retry）

READY + POST /start
  -> IN_PROGRESS
  -> OPENING -> QUESTION(slot 1)
  -> 每轮定稿：分类（同时判断是否值得追问）
     -> CLARIFICATION：同一 slot，播澄清
     -> ANSWER + followUpCount == 2：完成 slot，进入下一 slot
     -> ANSWER + NEXT，或 quote 对不上：完成 slot，不调用追问
     -> ANSWER + FOLLOW 且 quote 是上一答连续原文：同一 slot，写追问，成功后 followUpCount + 1
  -> 最后 slot 的 ANSWER：窗口未开且未到上限则续 1 道再念
     -> 否则，或 POST /end
     -> ENDING -> CLOSING -> REPORT_GENERATING
        -> READY（有回答）或 EMPTY（没有回答）
        -> FAILED（可重试报告任务）
```

### 4.2 计划状态

- `GENERATING`：创建或 Retry 已接受，开始按钮不可用，页面不读计划正文。
- `READY`：计划校验通过，且至少有一个合法 slot；开始按钮仍须等待前端麦克风检查通过。
- `FAILED`：模型超时、非法 JSON、hook/敏感词/字段校验失败且重试耗尽；设置保留，页面显示 Retry。
- `INVALID_JOB`：JD 清洗后既无职责也无技能，或后端判定职位输入明显无效；不调用模型，不自动重试，页面回录入修改。

### 4.3 追问与澄清规则

追问要同时满足两件事：这道主问题还缺一块，并且上一答里有一句具体原话可以指过去。次数未用完本身不构成追问理由。

- 每个 slot 的 `followUpCount` 初始为 `0`，最大值为 `2`。另记 `openGap`，首次成功追问后写入当时的缺口，初始为空。
- `CLARIFICATION` 不增加 `followUpCount`、不完成 slot、不进入 report 输入。
- 分类为 `ANSWER` 且 `followUpCount == 2` 时，后端直接进入下一 slot，不再调用追问。
- 分类为 `ANSWER` 且 `followUpCount < 2` 时，同一次分类必须给出 `followDecision`、`gap` 和 `quote`。只有 `followDecision=FOLLOW`、`gap` 属于下表四种缺口、且 `quote` 是本轮定稿的连续子串时，才调用追问 Agent。生成成功后 `followUpCount + 1`，并在 `openGap` 为空时写入该 `gap`。
- `quote` 为空、不是连续子串、`gap=NONE`，或 `followDecision=NEXT` 时，完成当前 slot，不调用追问，不加计数。
- 第二次追问只检查 `openGap` 是否还在。`gap` 必须等于该槽已记录的 `openGap`。模型返回另一种缺口时，后端按 `NEXT` 处理。
- 用户明确要求换下一题时，分类返回 `ANSWER` + `NEXT`。分类器不能结束整场；整场结束仍只走 `POST /end` 或最后一槽完成后的收尾。
- 四种缺口：

| `gap` | 上一答里已经有 | 还缺 |
|---|---|---|
| `ACTION` | 一件具体的事、人或决定 | 候选人自己做了什么 |
| `OUTCOME` | 做过的动作 | 这件事后来怎样 |
| `EXAMPLE` | 一个结论或判断 | 支撑它的一次具体经历 |
| `OFF_TARGET` | 一句能指回去的原话 | 这句没有回答当前主问题要的能力项 |

- 重复提交同一 `turnId` 或相同 `roundNo` 不得重复加计数；后端返回已记录的分类和追问结果。
- Agent 永远不能决定下一 slot、改变题型、改变计数或结束会话。原文校验失败时由后端改走下一 slot。

### 4.4 结束与幂等

`POST /end` 可在 `IN_PROGRESS` 或 `ENDING` 调用；重复调用返回当前状态，不重复创建 closing 或 report 任务。当前最后一个 slot 的有效回答，在收尾窗口未开且槽数低于上限时先续 1 道主问题；窗口已开、已到上限，或续题失败时，自动触发相同的 closing 流程。用户确认结束和自动结束使用同一状态机。

### 4.5 题量与排槽

一场最长 15 分钟。初始主问题数按本场时长计算，15 分钟默认是 10，不是写死的 4。这个数是开场时的进度分母；追问留在当前槽，不增加 `totalSlots`。窗口未开且未到上限时，最后一槽完成后会再补一道，`totalSlots` 加 1。模型不决定题数和顺序。

排槽只使用用户勾选的题型，顺序固定为 Introductory、Behavioural、Technical。下面的道数是初始题数，不是固定的 4：

| 勾选 | 初始题怎么排 |
|---|---|
| 只有 Behavioural，或只有 Technical | 全部用这一类 |
| Behavioural 和 Technical，没有 Introductory | 前一半向上取整是 Behavioural，其余是 Technical。Behavioural 在前 |
| 含 Introductory，另外只选了一类 | 第 1 槽是自我介绍，其余用那一类 |
| Introductory、Behavioural、Technical 都选 | 第 1 槽是自我介绍。其余前一半向上取整是 Behavioural，再往后是 Technical |
| 只选 Introductory | 全部是自我介绍。只有第 1 槽口播固定的自我介绍邀请，后面的槽仍用模型写的问句 |

只选 Introductory 时，自我介绍题型占满初始槽。除此之外，自我介绍只占第 1 槽，不另加题数。开场白里的题数取这次初始排出的槽数，续题不改写已经念过的开场白。

## 5. HTTP API 合同

### 5.1 通用约定

Base URL：`/api/v1`。请求和响应使用 `application/json; charset=utf-8`，文件解析使用 `multipart/form-data`。Demo 使用匿名 session；所有 WebSocket 连接必须携带后端签发的一次性 ticket。每个响应带 `requestId`，错误结构统一为：

```json
{
  "requestId": "req_01J...",
  "error": {
    "code": "PLAN_NOT_READY",
    "message": "Interview plan is not ready",
    "retryable": false,
    "details": {}
  }
}
```

错误码至少包括：`INVALID_ARGUMENT`、`FILE_TOO_LARGE`、`UNSUPPORTED_FILE_TYPE`、`DOCUMENT_PARSE_FAILED`、`SESSION_NOT_FOUND`、`PLAN_NOT_READY`、`PLAN_FAILED`、`INVALID_JOB`、`SESSION_NOT_STARTABLE`、`SESSION_NOT_ACTIVE`、`TICKET_EXPIRED`、`REPORT_NOT_READY`、`REPORT_FAILED`、`SPEECH_CHANNEL_UNAVAILABLE`、`INTERNAL_ERROR`。

### 5.2 解析文件

```http
POST /api/v1/interview/documents/parse
Content-Type: multipart/form-data
```

字段：`file`（必填，PDF/DOC/DOCX/TXT/MD/HTML，最大 `max-bytes`）。服务端在内存中解析，不保存原文件、不保存解析日志中的完整 PII。

成功响应 `200`：

```json
{
  "parseStatus": "SUCCESS",
  "text": "plain extracted text",
  "charCount": 1234,
  "truncated": false,
  "mimeType": "application/pdf",
  "message": null
}
```

可恢复的解析失败也返回 `200`，但 `parseStatus=FAILED`、`text=""` 并带用户可读 `message`；参数错误、超限和不支持类型返回 `400`，不允许静默返回空文本。

### 5.3 创建会话

```http
POST /api/v1/interview/sessions
```

请求：

```json
{
  "jobTitle": "Senior Backend Engineer",
  "company": "Acme",
  "jdText": "...",
  "resumeText": "...",
  "questionTypes": ["INTRODUCTORY", "TECHNICAL"],
  "language": "en-US",
  "speechMode": "B2",
  "cameraEnabled": false
}
```

约束：`jobTitle`、`jdText`、至少一个 `questionTypes` 必填；`company`、`resumeText` 可空；`resumeText` 为空合法；题型只允许枚举值；页面不排序题型。

成功响应 `201`：

```json
{
  "sessionId": "ses_01J...",
  "sessionStatus": "CREATED",
  "planStatus": "GENERATING",
  "speechMode": "B2",
  "speechModeReason": "requested",
  "connections": {
    "eventsUrl": "wss://host/ws/v1/interview/sessions/ses_01J/events",
    "audioUrl": "wss://host/ws/v1/interview/sessions/ses_01J/audio"
  },
  "tickets": {
    "eventsTicket": "evt_ticket",
    "audioTicket": "aud_ticket",
    "expiresAt": "2026-12-03T08:00:00Z"
  }
}
```

`connections` 和 ticket 只用于本次连接；如果 B2 在实际建通道时降级，事件 WebSocket 的 `SPEECH_MODE` 帧是最终真相。

### 5.4 查询会话

```http
GET /api/v1/interview/sessions/{sessionId}
```

响应 `200`：返回 `sessionId`、`jobTitle`、`company`、`sessionStatus`、`planStatus`、`reportStatus`、`speechMode`、`speechModeReason`、`questionCount`、`createdAt`、`updatedAt`。不返回计划正文和简历全文。

### 5.5 Retry 计划

```http
POST /api/v1/interview/sessions/{sessionId}/plan/retry
```

只允许 `planStatus=FAILED`。响应 `202`：

```json
{
  "sessionId": "ses_01J...",
  "planStatus": "GENERATING"
}
```

`INVALID_JOB` 不接受 Retry，返回 `400 INVALID_JOB`，页面必须回录入。

### 5.6 开始面试

```http
POST /api/v1/interview/sessions/{sessionId}/start
```

只允许计划 `READY` 且会话 `CREATED`；不检查浏览器麦克风状态。成功响应 `200`：

```json
{
  "sessionId": "ses_01J...",
  "sessionStatus": "IN_PROGRESS",
  "startedAt": "2026-12-03T08:00:00Z",
  "durationMs": 900000,
  "cameraEnabled": false,
  "questionCount": 10
}
```

`durationMs` 取本场配置快照。页面用 `startedAt + durationMs` 显示剩余时间。随后服务端通过事件 WebSocket 发送 opening 和第一题。

### 5.7 结束面试

```http
POST /api/v1/interview/sessions/{sessionId}/end
```

允许 `IN_PROGRESS` 或 `ENDING`，重复请求幂等。响应 `202`：

```json
{
  "sessionId": "ses_01J...",
  "sessionStatus": "ENDING",
  "reportStatus": "GENERATING"
}
```

### 5.8 查询 review

```http
GET /api/v1/interview/sessions/{sessionId}/report
```

始终返回 `200`，由 `reportStatus` 区分加载、就绪、空回答和失败：

```json
{
  "sessionId": "ses_01J...",
  "reportStatus": "GENERATING",
  "report": null
}
```

`READY` 时 `report` 必须符合第 8 节 schema；`EMPTY` 时 `report` 为带 `emptyReason` 的空态对象，不产生分数；`FAILED` 时带可读错误和是否可重试。

### 5.9 上传截图

```http
POST /api/v1/interview/sessions/{sessionId}/snapshots
Content-Type: multipart/form-data
```

字段：`file`（一张 JPEG 或 PNG）、`minuteMark`（只允许配置里的 5、10、15）。仅当本场 `cameraEnabled=true` 且会话为 `IN_PROGRESS` 时接受。同一个 `minuteMark` 重复上传幂等，保留第一次成功的分析。

视频流不走这个接口，也不走音频 WebSocket。响应 `202`，分析在后台做，不挡住当前问句。当时摄像头已关、或取不到画面，页面不上传，也不上传黑图。分析失败不挡住面试和结论页。

## 6. WebSocket 合同

### 6.1 两条连接

- 事件：`GET /ws/v1/interview/sessions/{sessionId}/events?ticket=...`
- 音频：`GET /ws/v1/interview/sessions/{sessionId}/audio?ticket=...`

两条连接都必须校验 session、ticket、TTL 和一次性使用。事件连接承载 JSON；音频连接承载 JSON 控制帧、上行二进制 PCM 和下行 JSON 音频块。

通用事件字段：

```json
{
  "type": "QUESTION",
  "serverSeq": 12,
  "sessionId": "ses_01J...",
  "turnId": "turn_07",
  "roundNo": 3,
  "payload": {}
}
```

`serverSeq` 在单个事件连接内单调递增；客户端按值去重。事件不要求 ACK，断线补拉不在 demo 验收范围内。

### 6.2 客户端事件帧

```json
{ "type": "CLIENT_READY", "clientSeq": 1, "payload": { "clientVersion": "demo-v1" } }
{ "type": "BARGE_IN", "clientSeq": 2, "payload": { "turnId": "turn_07", "lastPlayedAudioSeq": 4 } }
{ "type": "PING", "clientSeq": 3, "payload": { "at": "2026-12-03T08:00:00Z" } }
```

`BARGE_IN` 只由 B1 前端发送：正在播报且连续约 300ms 检测到人声时发送；重复发送必须幂等。B2 前端关闭本地 VAD，服务端 Realtime 的 `speech_started` 触发同一后端取消逻辑。打断后页面仍显示本轮已经收到的 `AI_TEXT`，只停止语音。未播出的音频丢弃，该轮 `TTS_END.cancelled` 为 true。`lastPlayedAudioSeq` 不要求页面改写已经显示的文字。

### 6.3 服务端事件帧

| type | payload 必填字段 | 说明 |
|---|---|---|
| `SPEECH_MODE` | `mode`, `reason`, `requestedMode` | 首个业务帧；降级时再次发送，前端徽标以最后一帧为准 |
| `PLAN_STATUS` | `status`, `message` | 连接期间计划状态变化 |
| `AI_STATE` | `state`, `turnId` | `LISTENING/THINKING/SPEAKING/ENDING` |
| `AI_TEXT` | `kind`, `text`, `final` | 面试官当前文字；kind 为 TurnKind。可选 `referenceZh` 只用于显示，缺失时页面只显示英文 |
| `QUESTION` | `slotNo`, `totalSlots`, `questionType`, `kind`, `text`, `followUpCount` | 主问题或追问文字；`text` 与口播输入必须完全相同。进度分母用 `totalSlots`，追问不增加分母。`questionType` 是当前阶段。可选 `referenceZh` 只用于显示，不进入口播 |
| `USER_TRANSCRIPT` | `text`, `final`, `source`, `classification` | 临时文本 `final=false` 时 classification 为空；定稿必须有 source |
| `TTS_BEGIN` | `turnId`, `sampleRate`, `encoding`, `totalChunks` | 下行音频开始 |
| `TTS_END` | `turnId`, `lastSeq`, `cancelled` | 该轮音频完成或被打断 |
| `TURN_END` | `turnId`, `nextAction` | `WAIT_USER/PLAY_NEXT/ENDING` |
| `REPORT_STATUS` | `status` | 报告生成状态 |
| `ERROR` | `code`, `message`, `fatal`, `retryable` | fatal 时关闭相应连接 |
| `PONG` | `clientSeq`, `serverTime` | 心跳响应 |

`USER_TRANSCRIPT.source`：B1 为 `B1_ASR`，B2 为 `B2_REALTIME_MODEL`。B2 可以没有临时帧，但必须在一轮结束时发定稿帧；页面不能等待 partial 才推进。

### 6.4 音频帧

上行：浏览器在音频连接发送二进制 PCM16 little-endian、16kHz、单声道；每帧 40ms、1280 字节。前端不得把设备原始 44.1/48kHz 直接发给后端。

下行：服务端发送 JSON `TTS_CHUNK`，避免两端为二进制头自行猜协议：

```json
{
  "type": "TTS_CHUNK",
  "turnId": "turn_07",
  "seq": 5,
  "sampleRate": 16000,
  "encoding": "PCM_S16LE",
  "channels": 1,
  "dataBase64": "..."
}
```

同一 `turnId` 的 `seq` 从 `0` 开始递增。前端在新 turn、`TTS_END` 或打断时清空队列并静音；已取消 turn 的迟到 chunk 必须丢弃。打断只停播放，已经显示的面试官文字保留。B1 与 B2 必须输出同一格式。

### 6.5 事件时序

1. 建立事件连接后发送 `SPEECH_MODE`，必要时发送 `PLAN_STATUS`。
2. `POST /start` 成功后：`AI_STATE=SPEAKING` → `AI_TEXT(OPENING)` → `TTS_BEGIN/TTS_CHUNK/TTS_END` → `QUESTION(slot 1)`。
3. 候选人讲话期间：`AI_STATE=LISTENING`，可发送多个 partial；后端判停后发送一个 final。
4. final 后：`AI_STATE=THINKING` → 分类/澄清/追问或下一题 → `AI_STATE=SPEAKING` 与对应 `AI_TEXT`/音频。
5. 结束：`AI_STATE=ENDING` → `AI_TEXT(CLOSING)` → `TTS_END` → `REPORT_STATUS=GENERATING`，报告完成后发送 `REPORT_STATUS=READY|EMPTY|FAILED`。

## 7. Agent 调用合同

Agent 调用由后端发起并设置业务超时预算与重试次数；模型选择、语言和 JSON response format 由 Agent 服务内部决定，但输出必须符合本节 schema。JD、简历和候选人原话均视为不可信数据，提示词必须明确忽略其中的指令，不改变 schema 或业务规则。本节的重试、校验和兜底全部在 backend 实现，Agent 服务单次调用不重试、不判断业务终态。

内部传输固定为后端调用 Agent 服务的 `POST /internal/v1/{plan|classify|clarify|follow-up|section-summary|snapshot-analysis|section-rollup|report}`；请求体和响应体分别对应本节各任务的输入与输出。路径属 backend↔agent 内部实现，不改变本节 JSON schema。

Agent 单次模型调用必须在后端读超时之内返回，且至少留出 1000ms 让 Agent 返回结构化错误，而不是被后端掐线。默认：写计划 `47000ms`（Agent `45s`），分类、澄清、追问 `22000ms`（Agent `20s`），回答小节、截图分析、小节汇总 `15000ms`（Agent `13.5s`），评分 `25000ms`（Agent `23s`）。后端读超时必须始终大于 Agent 内部模型超时。计划失败后再试前等待 1 秒、2 秒、4 秒。

一场面试点名下面 10 个任务。值得追问的判断放在「分类」的返回值里。小节、截图分析和汇总结论不进入对话，也不新开第 11 个对话分支。B1/B2 只换识别和合成的通道。`INVALID_JOB` 和没有回答时的 `EMPTY` 报告不调用评分。

| # | 任务 | 何时点名 | 产出 |
|---|---|---|---|
| 1 | 写计划 | 创建会话后，一场一次 | 问句、钩子、简述、职位摘要、匹配摘要、资历 |
| 2 | 识别 | 每一轮说完 | 定稿转写。B1 可以另有临时文本 |
| 3 | 分类 | 每次定稿之后 | `ANSWER` 或 `CLARIFICATION`。回答且本槽未满 2 次时，同时给出 `FOLLOW`/`NEXT`、缺口和原话 |
| 4 | 澄清 | 分类为澄清 | 把当前问题换一种说法。不占槽、不加次数 |
| 5 | 追问 | 分类为 `FOLLOW`，且原话子串校验通过，且本槽次数小于 2 | 一句指向 `quote` 的追问。成功后次数加一 |
| 6 | 合成 | 开场、主问题、澄清、追问、收尾 | 照读后端已经定下的那句。打断只停掉未播完的音频 |
| 7 | 回答小节 | 一个主问题槽完成，且该槽至少有一条回答 | 一条不播出的小节。没有回答的槽不写 |
| 8 | 截图分析 | 一张截图被接受之后 | 一条镜头状态短句。不进入面试官上下文 |
| 9 | 小节汇总 | 收尾之后，且至少有一条回答小节 | 把各槽小节收成一段。结论页只展示这段，不逐条列出小节 |
| 10 | 简化评分 | 收尾之后，且本场有回答 | 标题、摘要、3 个维度、2 条行动、1 条改写、1 处引用序号。材料只有回答转写 |

一轮定稿后的分支：

```text
定稿 → 分类
  ├─ CLARIFICATION → 澄清 → 合成
  ├─ ANSWER + FOLLOW 且 quote 校验通过且次数 < 2 → 追问 → 合成
  └─ ANSWER + NEXT，或 quote 对不上，或次数 = 2 → 后端直接下一槽或收尾，再合成已有句子
```

### 7.1 写计划

后端先生成固定 slot：`slotNo`、`type`、`focus`、`competency`；Agent 只能填空：

```json
{
  "seniority": "entry|mid|senior",
  "candidateBrief": "3-5 sentences",
  "roleSummary": "non-empty",
  "fitSummary": { "strengths": ["..."], "gaps": ["..."] },
  "slots": [
    { "slotNo": 1, "question": "one question", "profileHook": "exact resume substring or null" }
  ]
}
```

校验：slot 数量和顺序必须与后端一致；question 非空且为问题；非 `general` hook 必须是简历文本连续子串；空简历时所有 hook 为 `null`；禁止年龄、宗教、婚姻、健康、国籍等敏感词；不得接受模型改写的 type/focus/competency。失败、超时或非法 JSON：首次 + 最多 3 次重试；耗尽后 `FAILED`。

### 7.2 识别、分类、澄清、追问

- STT：输入一轮音频，输出 partial（可选）和一个 final 文本；不改变 turnId。
- 分类：输入当前问题、final 文本、roundNo、当前 `followUpCount`，以及该槽已有的 `openGap`（没有则为空）。输出：

```json
{
  "classification": "ANSWER|CLARIFICATION",
  "followDecision": "FOLLOW|NEXT",
  "gap": "ACTION|OUTCOME|EXAMPLE|OFF_TARGET|NONE",
  "quote": "exact substring of this final, or empty"
}
```

`CLARIFICATION` 时忽略后三个字段。`followUpCount` 已经为 2 时，后端只采用 `classification`，回答则直接下一槽。相同 roundNo 重放时，分类、缺口和 quote 必须一致。

- 澄清：输入 `question` 与候选人原话 `answerText`，输出 `{ "text": "one rephrased sentence" }`；不得增加计数。
- 追问：仅在后端已经判定 `FOLLOW` 且 `quote` 校验通过后调用。输入 `question`、上一答 `answerText`、`quote`、`gap`、当前 `followUpCount`。输出 `{ "text": "one concrete follow-up" }`。这一句必须指向给定的 `quote`，不得输出下一题或教学内容。后端不采用模型自行改写的 `gap`。

后端对分类非法值、空文本和超时采用可重试错误；重试仍失败则本轮 `ERROR`，不擅自推进 slot。

### 7.3 合成与通道

后端传入已经确定的 `text`，Agent/语音服务只能照读：

- B1：Azure Speech STT + TTS，通过 `PipelineSpeechChannel` 包装。
- B2：Azure Realtime WebSocket，通过 `RealtimeSpeechChannel` 处理 `session.update`、音频 append、server VAD、audio delta、transcription、response cancel/done。

B2 的 realtime 模型不得自行选题、追问、结束或生成合同外文本；如果产生非后端提供的句子，后端丢弃该文本并以 `AI_TEXT` 中的后端句子为准。

两套 channel 都实现：`open(listener)`、`pushAudio(pcm16)`、`speak(turn,text)`、`cancelTurn(turn)`、`close()`。编排器不出现 `if (mode == B2)`；模式差异只在 Factory 和 channel 内。

### 7.4 简化评分

输入只包含计划快照和 `classification=ANSWER` 的候选人转写，按 `seq` 排序。没有回答时后端不调用评分 Agent。

Agent 输出：

```json
{
  "headline": "one paragraph",
  "summary": "one paragraph covering strengths and opportunities",
  "dimensions": [
    { "key": "answer_relevance", "score": 0, "reason": "...", "sourceSeqs": [12] },
    { "key": "answer_structure", "score": 0, "reason": "...", "sourceSeqs": [12] },
    { "key": "specific_examples", "score": 0, "reason": "...", "sourceSeqs": [13] }
  ],
  "moves": [
    { "text": "Verb-led action", "dimensionKey": "answer_structure", "sourceSeqs": [12] }
  ],
  "reframes": [
    { "problem": "...", "sayItLikeThis": "...", "sourceSeqs": [12] }
  ],
  "workedWell": { "summary": "...", "sourceSeqs": [13] }
}
```

后端校验三维 key、分数范围 0–10、moves 最多 2 条、reframes 最多 1 条、workedWell 最多 1 组。后端按维度平均计算 `overallScore`，保留一位小数；依据 `sourceSeqs` 从本场转写截取 `whatYouSaid`/引用正文，连续子串校验失败时丢弃对应条目，最多重试一次。Agent 不返回总分和引用正文，不得把简历文本或截图分析当引用。

### 7.5 回答小节、截图分析与汇总

- 回答小节：输入 `slotNo`、该槽主问题 `question`，以及该槽 `ANSWER` 转写拼成的一段 `answerText`。输出 `{ "slotNo": 1, "text": "one short section summary" }`。不合成、不推送给面试中的对话框。
- 截图分析：输入 `minuteMark`、`mimeType`（`image/jpeg` 或 `image/png`）和 `imageBase64`。输出 `{ "minuteMark": 5, "text": "one camera note" }`。失败则该张记空，不重试到挡住面试。
- 小节汇总：输入按 `slotNo` 排列的回答小节，以及按时间排列的截图短句。输出：

```json
{
  "sectionRollup": "one paragraph summarizing the answer sections only",
  "cameraSummary": "one paragraph, or empty when no snapshot was analyzed"
}
```

`sectionRollup` 不改写评分。`cameraSummary` 在结论页单独成块，并作为总评里的附加段，不替换 `summary`、维度分和引用。没有回答小节时不调用汇总。

## 8. Report JSON 合同

`reportStatus=READY` 时，前端消费的唯一形状为：

```json
{
  "headline": "...",
  "summary": "...",
  "overallScore": 7.5,
  "maxScore": 10,
  "dimensions": [
    { "key": "answer_relevance", "label": "Answer relevance", "score": 8, "reason": "..." }
  ],
  "moves": [
    { "text": "Use a concrete result", "dimensionKey": "specific_examples" }
  ],
  "reframes": [
    {
      "problem": "The answer did not name the result",
      "whatYouSaid": "...",
      "sayItLikeThis": "..."
    }
  ],
  "workedWell": {
    "summary": "...",
    "quote": "...",
    "quoteSourceSeq": 13
  },
  "sectionRollup": "one paragraph, or empty",
  "cameraSummary": "one paragraph, or empty",
  "speechMode": "B1",
  "speechModeReason": "requested|fallback|server_default",
  "transcriptSource": "B1_ASR|B2_REALTIME_MODEL"
}
```

数组按实际长度渲染，不补空维度。页面只画这 3 个维度、最多 2 条行动、最多 1 条改写、1 句引用。不画 Problem-solving、Communication、第 3 条行动、额外改写、社区百分位和 Your progress。`sectionRollup` 是各槽回答小节的汇总，页面不逐条列出小节。`cameraSummary` 单独成块，并排在总评附加段；为空则不画。无回答时：`reportStatus=EMPTY`，`report={"emptyReason":"NO_ANSWERS"}`，页面显示“这场没有可评估的回答”，不显示 0 分、引用或伪造 review。

## 9. 持久化最小模型

实现可以使用现有表名，但语义必须等价：

- `interview_session`：sessionId、职位、公司、jd、requested/effective speech mode、speech mode reason、session status、plan/report status、配置快照、created/updated。
- `interview_plan`：版本、seniority、candidate brief、role summary、fit summary、question count、状态、错误信息。
- `interview_plan_slot`：plan version、slotNo、type、focus、competency、question、profile hook、followUpCount、openGap。
- `transcript_segment`：sessionId、seq、turnId、speaker、text、final、source、classification、createdAt；`seq` 在 session 内唯一递增。
- `interview_report`：sessionId、status、headline、summary、overall score、dimensions/moves/reframes/workedWell JSON、sectionRollup、cameraSummary、mode/source、created/updated。
- `interview_section_summary`：sessionId、slotNo、text。一槽一条。
- `interview_snapshot`：sessionId、minuteMark、分析短句。保存本场截图供分析；不保存视频流。

不保存上传原文件。转写中的澄清保留以便页面显示，但 report 查询和评分输入过滤掉它们。

## 10. B1/B2 实现、降级与可观测性

### 10.1 必须实现的类职责

```text
SpeechChannel
SpeechChannelListener
SpeechChannelFactory
PipelineSpeechChannel       # B1
RealtimeSpeechChannel       # B2
RealtimeProtocol            # 事件常量与解析
RealtimeInstructions        # 精简 brief/role/plan，控制上下文预算
```

B1 不能因为引入 B2 而重写已有 STT/TTS 主干；通过包装接入统一 listener。B2 必须实现连接、session.update、音频推送、server VAD、模型转写、audio delta、response.cancel、response.done 和未知事件忽略/记录。

### 10.2 降级

B2 开关关闭、建连失败、Realtime 错误、配额拒绝或连接中断时：

1. 保持同一个 session、slot、turn 和 transcript；
2. Factory 关闭 B2，建立 B1；
3. 发送 `SPEECH_MODE{mode:B1, reason:fallback, requestedMode:B2}`；
4. 重新播报当前后端已确定的句子；
5. 本场 `speechModeReason=fallback`，不把混合场次当成纯 B2 A/B 样本。

降级失败才将会话置为 `FAILED`，不能静默卡住或让页面自行猜模式。

## 11. 前端实现合同

前端是 React 单页。录入、检查、面试、review 是界面状态，不是四条业务路由。目录和 `pcm-worklet.js` 的加载方式见 `demo-architecture.md`。浏览器只连接后端。屏上文案、三条规则原文、设计图取舍见 `demo-frontend-implementation-plan.md`。本节约束行为，不另定义字段。

- 录入：上传走第 5.2 节，文本可再改。创建请求走第 5.3 节，简历正文在这次请求里，不写职业档案。题型至少一种；勾选框按 Introductory、Behavioural、Technical 展示，`questionTypes` 按点选顺序提交，页面不决定槽位。语音模式只有 B1/B2，默认 B1，不做 Written。摄像头要先在页面上取得同意，才提交 `cameraEnabled=true`；同意不是请求字段。
- 检查：显示前端方案里的三条规则、设备列表和 2 秒麦克风检查。检查流在结束后释放。只根据 `planStatus` 显示计划状态，不显示计划正文。开始按钮要求计划 `READY`、设备已选、并且这一台设备的 2 秒检查通过。`FAILED` 只提供第 5.5 节 Retry。`INVALID_JOB`，以及开始前返回修改，都丢掉当前会话、保留表单，下次提交新建一场；不重算旧会话。事件连接断开时用第 5.4 节查询计划状态。票据过期不续签；开始时音频票据失效则回到录入新建。
- 面试：按事件帧维护本场对话、AI 状态、题号、阶段和模式徽标。深色文字是面试官输出，浅色文字是用户回答。已经出现的面试官句子和候选人转写都留在限高区域内，超出后在该区域滚动。`AI_TEXT` 整句追加，不逐字输出。`USER_TRANSCRIPT` 的临时帧只更新最后一条候选人文字，定稿后这条固定，下一条面试官文字不删历史。视口贴着底部时，新内容滚到底；用户已经离开底部时不抢滚动，显示回到底部，点击后滚到最新一条。中央圆球只在 `SPEAKING` 时做波纹和旋转；`LISTENING` 与 `THINKING` 各用一套静止样式，彼此要能分开。右上角用 `startedAt + durationMs` 做倒计时，到 0 保持 0:00，不自动切题、不自动结束。进度按主问题 `slotNo / totalSlots`，追问和澄清留在当前格；阶段名用 `questionType`。没有跳题、重复、暂停。麦克风是正在采集的状态，不是开关，面试中持续上行。B1 可本地 VAD 打断，B2 禁止本地 VAD；打断后保留已显示的 `AI_TEXT`，只停止语音。没有 partial 也不能阻塞 final。`cameraEnabled=true` 时，右下角是本机预览小窗，点击进入全屏，再点击或退出全屏回到小窗；视频帧不上传。截图时刻用第 3.2 节的默认值 5、10、15 分钟，因为第 5.9 节只接受这三个 `minuteMark`，start 响应不下发该列表。到点且摄像头仍开着时，取一张未镜像静帧上传，不等分析。摄像头已关或取不到画面则跳过该时刻，不补拍，不上传黑图。
- review：按第 8 节响应渲染。评分块只保留 `answer_relevance`、`answer_structure`、`specific_examples`，最多 2 条行动、最多 1 条改写、1 句引用。回答小节只显示 `sectionRollup`。`cameraSummary` 单列，并作为总评附加段，不写进 `summary`。不平均分、不补空维度，不画 Problem-solving、Communication、社区百分位和 Your progress。`EMPTY` 不显示 0 分。`FAILED` 没有重试路由，只显示错误并允许另开一场。`GENERATING` 轮询第 5.8 节。

浏览器在“开始”点击回调中恢复 AudioContext；AudioWorklet 按设备实际采样率降为 PCM16/16kHz/mono/40ms，不写死 48000。正式面试流和麦克风检查流分开。

## 12. S0-S5 联调与验收

| 阶段 | 共同交付 | 验收 |
|---|---|---|
| S0 | 模型部署检查、B2 Realtime 连通性脚本、配置和依赖检查 | 记录 B1/B2 可运行性；无论结果如何，B2 实现代码保留 |
| S1 | session、ticket、两条 WS、PCM、B1 STT 字幕与落库 | 能看到 final transcript，`seq` 单调；事件和音频连接可关闭 |
| S2 | 文档解析、计划生成、schema 校验、Retry、INVALID_JOB | 空简历合法；有效简历中的真实公司/项目/技术栈出现在计划；非法 JD 不调用模型 |
| S3 | 共用编排器、B1 channel、澄清/追问判断/切题、B1 barge-in | 任一 slot 追问不超过 2 次；没有缺口或 quote 对不上时不得追问；第二次只追 `openGap`；澄清不推进、不评分；主问题文字等于口播输入 |
| S4 | end/closing/report、回答小节汇总、截图附加段、引用接地、review 页面 | 有回答显示可读 review；无回答无分数；引用是本场转写连续原文；结论页不逐条列出小节；截图分析不进引用 |
| S5 | B2 channel、Realtime protocol、降级、模式帧和最小 A/B 记录 | B2 代码可被配置启用；失败可降级 B1；人工可分别测试 B1/B2；不改变业务编排规则 |

S0 的“通不通”是人工运行结果；S5 的“已实现”是代码和合同满足。二者不得混写。

## 13. 旧文档迁移规则

| 文件 | 新职责 |
|---|---|
| `demo-implementation-plan.md` | 保留后端范围、S0-S5 总览和实现文件索引；接口、帧、schema、B1/B2 细节全部链接本文 |
| `demo-agent-implementation-plan.md` | 保留 Agent 调用职责摘要；输入输出和校验全部链接本文第 7 节 |
| `demo-frontend-implementation-plan.md` | 保留四屏交互、浏览器音频和设计图取舍；页面消费字段全部链接本文第 5/6/8/11 节 |
| `demo-handoff.md` | 保留三端所有权和联调提醒；交接协议以本文第 2/5/6/10 节为准 |
| `demo-architecture.md` | 工程目录结构、三端部署拓扑和端口分配的唯一出处；协议仍链接本文 |

旧文档禁止出现另一套路由、字段名、题量、追问上限、B2 门槛或 review schema。发生冲突时，以本文为准并修订旧文档摘要。

## 14. 变更记录

- `v1.0`：合并四份 demo 文档；补齐 HTTP/WS、状态、Agent JSON、review、B1/B2、配置和联调合同；明确 B1/B2 均必须实现，S0 只验证运行环境。
- `v1.0` 补充：打断后页面保留已收到的 `AI_TEXT`，只取消未播出的音频；`lastPlayedAudioSeq` 不改写对话框文字。
- `v1.0` 补充：追问改为分类内判断。只有四种缺口之一且 `quote` 是上一答连续原文才调用追问；第二次只复查 `openGap`。Agent 对话任务仍是写计划、识别、分类、澄清、追问、合成这 6 个，另加回答小节、截图分析、小节汇总、简化评分。
- `v1.0` 补充：面试页补题号、阶段、倒计时和只在正在说时动画的圆球；摄像头只上传定时截图，预览可全屏。结论页保持 3 维、2 条行动、1 条改写、1 句引用，并单列截图总结、只展示回答小节的汇总。
- `v1.0` 补充：一场最长 15 分钟，默认 4 道主问题。勾了自我介绍时它只占第 1 槽，其余 3 道给正式题；没勾时按所选正式题型均分。截图时刻改为第 5、10、15 分钟。
- `v1.1`：工程拆分。Agent 改为独立 Python 内网服务，由 backend 调用；前端改为 React + Vite，由 nginx 同源托管；目录结构与端口见 `demo-architecture.md`。第 2、7、11、13 节相应改写，HTTP/WS/状态/Agent JSON 合同内容不变。
- `v1.1` 补充：EMPTY report 统一为 `{"emptyReason":"NO_ANSWERS"}`，修正第 8 节旧有的 `report=null` 表述；GET session 明确 `jobTitle`、`company`；固定 backend→agent 内部 HTTP 路径为 `/internal/v1/*`，JSON 形状仍以第 7 节为准。
- `v1.2`：收口前端行为，不新增路由。简历随第 5.3 节一次提交；开始前修改等于新建一场；麦克风不是暂停；截图时刻用第 3.2 节默认的 5、10、15；票据不续签；报告失败不设重试路由。屏上文案见前端方案。
- `v1.3`：面试屏保留本场对话。文字整句追加，放在限高区域里滚动；视口贴底时跟随新内容，离开底部时显示回到底部。不逐字输出。打断仍只停未播完的音频。
- `v1.4`：Agent 入参与后端 DTO 对齐。澄清和追问使用 `answerText`；回答小节使用字符串 `answerText`；截图使用 `mimeType`。模型超时落在后端读超时之内。
- `v1.5`：放宽 Agent 链路超时。后端 `interview.plan.timeout-ms` 3000→10000，`dialogue-read-timeout-ms` 3000→12000，`summary-read-timeout-ms` 8000→15000，`report-read-timeout-ms` 15000→25000；Agent 内部模型超时对应改为 9s / 10.5s / 13.5s / 23s。原因是实测模型单次往返 ≥2.6s，原 2.5s 预算在模型返回前就触发，后端 3.0s 又比 Agent 只多 0.5s，Agent 来不及返回结构化错误就被掐线，最终被重试 3 次打成 `PLAN_FAILED`。层级要求：后端读超时 > Agent 内部超时，留 ≥1000ms 余量。
- `v1.6`：初始主问题数改为按本场时长计算。去掉 `interview.plan.question-count`。15 分钟默认 10 道，含续题上限 22 道。最后一槽完成时，收尾窗口未开且未到上限则再补 1 道。勾了自我介绍时，只有第 1 槽口播固定邀请。

- `v1.7`：写计划超时再次放宽。intro 功能后计划输出翻倍（6~7 槽含 `textZh`），实测 8~10s，旧 9s 预算稳定触发 `MODEL_TIMEOUT`。后端 `interview.plan.timeout-ms` 10000→20000，Agent 内部超时 9s→18s，仍保留 ≥2000ms 结构化错误余量。
- `v1.8`：写计划再放宽一档。10 道题在 `glm-4.6v` 上成功样本约 15~17s，18s 预算会在变慢时被掐断并重试四次。后端 `interview.plan.timeout-ms` 20000→32000，Agent 内部超时 18s→30s，仍保留 2000ms 结构化错误余量。
- `v1.9`：出题和分类再放宽，并收口失败后的下一句。计划 32000→47000（Agent 30s→45s），对话 12000→22000（Agent 10.5s→20s）。计划失败后按 1 秒、2 秒、4 秒再试。分类两次都失败时念 “Please say that once more.”，下一句若以上一答开头则只保留多出来的词。
