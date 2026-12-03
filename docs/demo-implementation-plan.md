# Demo 实现方案 · 模拟面试最小竖切 + 语音双轨（B1/B2）

> 版本：v0.1（2026-12-03）· 性质：**实施用方案**，从 `backend-design-overview.md` v0.11 抽取"能跑通链路"的最小子集
> 目标（用户原话）：先实现 demo 项目 → 看整个模拟面试链路能否走通 → 实现**简单**的 B1/B2 两套 → 看哪个效果好
> 口径（已确认）：**竖切优先 + 正式 schema/契约**（表结构与 WS 帧按 v0.11 定稿建，不做一次性脏原型）
> 本文档不替代设计文档；与 v0.11 冲突处**以 v0.11 为准**，本文只裁剪范围。新增能力（文件上传）见 §2 与 §8-D1。

---

## 0. 一页结论

| 项 | 结论 |
|---|---|
| 竖切链路 | **6 步**：录入 JD+简历 → 生成 plan（题目）→ 语音对话 → 转写落库 → 结束 → 输出 review |
| 链路走通的判据 | **S4 完成即"链路走通"**：一场完整英文语音面试 + 一份可读 review，全程无人工干预、无手动切题按钮 |
| "让大模型知道简历和 JD"的正确姿势 | **不是一路把全文塞进每一轮对话**，而是：一次性消化成 plan+brief（L1）→ 每轮只带消化结果+profile 摘要（L2）→ B2 的 32K instructions 里只放精简版（L3）。见 §2.3 |
| 简历/JD 录入 | **文件上传（Tika 解 pdf/docx/txt/md/html）+ 粘贴文本双通道**；推荐"解析即回填"，服务端不新增落库路径（§2.2） |
| B1 | 现行主线，`PipelineSpeechChannel` 包住已有 `SttService`/`TtsService`，**逻辑平移不重写** |
| B2 | 先跑 **S0 连通脚本**（凭据/区域未知，V9），通了才写 `RealtimeSpeechChannel`；不通则 demo 只有 B1 可跑，B2 代码留开关关闭 |
| review | demo 版**简化**（headline+summary+3 维+2 moves+1 引用），复用 `interview_report` 同一张表同一批列；**明确不满足 VCC-1170 完整 AC**（§4） |
| 工作量粗估 | 单人 **约 6–7 人日**（S0 0.5 + S1 1 + S2 1 + S3 1.5–2 + S4 1 + S5 1–1.5）；S5 依赖 S0 结论 |
| 最大不确定项 | ① B2 能否建 deployment（V9/R18）② gpt-4o 系 SE Asia 可用性（**R20，影响 B1 全部 LLM 调用**）③ Tika × Spring Boot 4 兼容性（新增 V13） |

---

## 1. 竖切链路与范围裁剪

### 1.1 链路（S4 时全部打通）

```
[录入] JD 文本/文件 + 简历文件/文本
   ↓ 解析成纯文本（§2.2）
[知识化] PlanService：全量 JD + 全量简历 → LLM 一次性产出
   {seniority, candidate_brief, role_summary, fit_summary{strengths,gaps}, plan_items[6]{type,focus,competency,profile_hook}}
   ↓ PLAN_STATUS=READY → 前端解锁 Start
[对话] start → opening → slot1 QUESTION
   候选人语音（PCM16/16k/mono/40ms）
     ├─ B1：PushAudioInputStream → Speech STT（partial+FINAL）→ 5s 答完 → classify → LLM SSE → 按句 TTS
     └─ B2：同一批 PCM → realtime WS（server VAD 切断播报）→ audio.delta + 自转写
   编排器（两模式共用）：slot 推进 · 追问 ≤2 硬上限 · 澄清不计 · closing 守卫
   ↓ 每个 FINAL 分段落 transcript_segment（seq 单调 + transcript_source）
[收尾] end（或最后一题答完）→ closing → ENDING → report 占位
   ↓
[评价] ReportService：按 seq 取全文 → LLM 产简化 review → 原文接地校验 → REPORT_READY
   ↓
[展示] review 页：分数 + strengths + improvements + "你当时说的 vs 可以这么说" + 模式徽标
```

### 1.2 竖切做 / 不做（对照 v0.11 全量范围）

| 做（竖切必需） | 本轮不做（v0.11 里有设计，但不阻塞链路） |
|---|---|
| session CRUD、create/start/end、ticket、GET session | `PUT settings` / `PUT job` 的 **plan 再生成 version 幂等**（先只做 create 时生成；S4 后补） |
| 简历/JD 录入（含文件解析） | career_profile 编辑器 UI（先用 PUT 直传 JSON + 文件解析回填 resumeText） |
| plan 生成 + schema 硬校验 + 3s×重试 + INVALID_JOB 终态 | golden set 六类人工评审（V10，属质量验证不属链路） |
| B1 全闭环：STT/答完判定/classify/LLM 流式/TTS/barge-in/AI_STATE | 20 路并发压测（NFR-5，链路通了再测） |
| B2 最小闭环：RealtimeSpeechChannel + 降级链 + SPEECH_MODE 帧 | B3/B4（对比报告里的中间方案，demo 明确不做） |
| transcript_segment 落库 + seq + transcript_source | 断线重连补拉 `GET transcript?afterSeq=`（先留接口，S5 后验） |
| 简化 review + REPORT_READY | 内部滚动总结 5min 窗口（**竖切用"结束时一次读全文"替代**，见 §4.3） |
| 模式徽标 + A/B 最小记录表 | progress 近 4 场折线（需多场数据，链路验证期无意义） |
| 心跳 watchdog（60s+120s→ABORTED） | Content Safety / 真实鉴权 / SAS 短存（生产 TODO） |

> **唯一一处"简化会伤契约"的取舍**：滚动总结（§7.2）在竖切里跳过。它是**上下文压缩优化**，不是链路节点——demo 一场面试按 6 题×2 追问 ≈ 18 轮，全文直接喂 report 的 prompt 完全放得下（128K 链路）。跳过它不影响任何 AC，且 `interview_summary`/`summary_task` 两张表**照样建**（S4 后补 Worker 即可，不用改表）。

---

## 2. 简历 + JD 如何变成大模型的知识

### 2.1 现有落点（v0.11 已定义，不新建概念）

| 输入 | 落库位置 | story 依据 |
|---|---|---|
| JD（职位名称/公司/描述） | `interview_session.job_title / company / jd` | VCC-1167 step1、VCC-1168 AC5 |
| 简历 | `career_profile.profile->resumeText`（JSONB 内文本字段） | VCC-1167 AC5/AC6、VCC-1168 输入 |
| 结构化 profile（技能/经历/学历） | `career_profile.profile` 其余键 | 同上 |

**结论**：文件上传只是**录入方式的扩展**，不新增业务实体——解析结果仍然写进这两个既有字段。这是本方案不破坏契约的关键。

### 2.2 上传通道设计（推荐方案 A）

| 方案 | 做法 | 评价 |
|---|---|---|
| **A. 解析即回填（推荐）** | 新增 `POST /public/interview/document/parse`（multipart）→ 返回 `{text, charCount, mimeType, parseStatus}` → 前端把文本填进 JD textarea / resumeText → 走**原有** `POST session` / `PUT career-profile` 落库 | ✅ 零新增落库路径、零 PII 持久化变更；✅ 用户能当场看到解析质量（PDF 双栏/扫描件解析出来是乱码时可直接改）；✅ 14 接口不变（只多一个无状态解析接口） |
| B. 上传即落库 | 文件直传 → 服务端解析 → 直接写 session.jd / profile.resumeText | ❌ 多两条写路径 + 解析失败要回滚语义；❌ 用户看不到就存了，垃圾进垃圾出 |

**方案 A 的实现要点**：

```java
// web/DocumentController.java（新增，无状态）
@PostMapping(value="/public/interview/document/parse", consumes=MULTIPART_FORM_DATA_VALUE)
R<ParsedDocVo> parse(@RequestParam("file") MultipartFile f)   // 不落盘、不入库、不缓存
```

- 解析：Apache Tika `AutoDetectParser` + `BodyContentHandler(maxChars)`；MIME 白名单（pdf/docx/doc/txt/md/html），其余 400。
- **不保存原文件**：只在内存解析后返回文本 → 简历是 PII，demo 阶段最小化留存（与决策 #9"不存录音"同一取向）。若产品要留原件，属新增需求（§8-D2）。
- 截断：`BodyContentHandler` 传上限，超出截断并在响应里回 `truncated=true`，前端提示"内容过长已截断"。上限是 **demo 占位值**（见 §2.4），真实值要按 token 预算实测。
- 失败兜底：解析异常/空文本 → `parseStatus=FAILED` + 提示改用粘贴。**不静默返回空串**（否则 plan 会拿空简历生成"通用题"，用户不知道原因）。
- Spring 侧：`spring.servlet.multipart.max-file-size` / `max-request-size` 必须同步放开，否则 413 发生在控制器之前，错误信息不可读。

### 2.3 知识注入的三层（**这是"让大模型知道"的实际机制**）

| 层 | 时机 | 放什么 | 为什么这么放 |
|---|---|---|---|
| **L1 plan 生成** | 一次性（create 后异步） | **全量** JD + **全量**简历文本（截断后） | 只有这一次可以"读整份材料"。产出 `candidate_brief`（3–5 句、含简历真实细节）、`role_summary`、`fit_summary{strengths,gaps}`、6 个 `plan_item{competency, profile_hook}` |
| **L2 每轮 converse** | 每次 AI 开口 | `brief` + `role_summary` + plan 明细（含 competency/profile_hook）+ profile **摘要** + 最近 20 轮 + 滚动摘要 | 全文每轮重放 = token 线性爆炸且延迟变差。知识已被 L1 消化成"考察点 + 简历钩子"，模型据此现场组织问题（AC2.5 追问不在 plan 内，靠 hook 引用） |
| **L3 B2 instructions** | 建连时 `session.update` | brief + role_summary + **plan 精简版** + profile 摘要 + 滚动摘要，**不放 20 轮原文历史** | realtime 输入上下文 **32K**（v0.11 §7.4 红线 6）。音频本身约 12.5 tokens/秒，20 分钟候选人语音 ≈ 15K → instructions 预算必须显著小于 B1 的 128K 链路 |

> **必须向用户/产品讲清的一点**：`profile_hook` 与 `candidate_brief` 的质量**决定了"大模型是否真的知道简历"**。如果 L1 生成的 hook 是泛泛之词，L2/L3 再省也没用——所以 S2 的验收看的就是"题目里有没有出现简历里的真实公司名/项目名/技术栈"（VCC-1168 AC3.5 的 demo 判据），而不是看 prompt 里塞了多少字。

**引用接地红线（R12，不因简化而豁免）**：review 里的 `what_you_said` / `worked_well.quotes` 必须由**代码按 `source_seqs` 从 `transcript_segment` 截取** + substring 校验，LLM 只产 issue/say_it_like_this/reasoning。简历内容**不得**作为引用来源（引用的是候选人当场说的话）。

### 2.4 新增配置（demo 占位值，全部标注待实测）

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 5MB        # demo 占位；须 ≥ interview.document.max-bytes
      max-request-size: 6MB

interview:
  document:                   # v0.1 本方案新增（v0.11 §4 尚无此块 → 待回填，§8-D1）
    enabled: true
    max-bytes: 5242880        # demo 占位（5MB）：上传文件硬上限，超限 400
    max-chars: 20000          # demo 占位：解析后文本截断上限；真实值应按 L1 prompt token 预算实测（新增 V14）
    keep-original-file: false # 只回文本，不存原件（PII 最小化；若产品要留原件 → §8-D2）
    allowed-mime-types:
      - application/pdf
      - application/msword
      - application/vnd.openxmlformats-officedocument.wordprocessingml.document
      - text/plain
      - text/markdown
      - text/html
```

`.env.example` 无新增（复用现有 key）。依赖新增：`org.apache.tika:tika-core` + `tika-parsers-standard-package`（**版本开工首日以官方当前版为准并 `mvn -o package` 验证**；体积约数十 MB，且 Tika × Spring Boot 4 兼容性未验证 → 新增 V13）。

---

## 3. 语音双轨的"简单实现"

### 3.1 抽象边界（一条铁律不变）

**编排器内不得出现 `if (mode == B2)` 分支**——模式差异只允许封在 `SpeechChannelFactory` + `PipelineSpeechChannel` + `RealtimeSpeechChannel`（+ `RealtimeProtocol`/`RealtimeInstructions`）里。理由（v0.11 §7.4）：业务真相（slot 推进、≤2 追问、澄清不计、答完判定、落库、报告接地）留在服务端，story AC 的可验收性才不因换模型而丢失。

接口沿用 v0.11 §8 定义，竖切只实现这些方法：

```java
interface SpeechChannel extends AutoCloseable {
  void open(SpeechChannelListener listener);      // B1: 建 recognizer；B2: WS 握手 + session.update
  void pushAudio(byte[] pcm16);                   // 两模式同一批帧、同一格式（前端零分支）
  void speak(TurnRef turn, String text);          // B1: 送 TTS 逐句合成；B2: instructions "read exactly" + response.create
  void cancelTurn(TurnRef turn);                  // B1: 停投 chunk；B2: response.cancel + 停投音频
  void close();
}
interface SpeechChannelListener {
  void onPartial(String text, long offsetMs);     // B2 可能永不触发 → 前端必须容忍（F2-13）
  void onFinal(String text, long offsetMs);       // → AnswerAggregator（复用同一个类）
  void onAudioChunk(TurnRef turn, int seq, byte[] pcm);  // → TTS_CHUNK 帧（两模式同帧语义）
  void onTranscriptDelta(TurnRef turn, String delta);    // B2 的 AI 侧自转写 → AI_TEXT（≠口播逐字真相，R17）
  void onTurnDone(TurnRef turn);                  // → TURN_END
  void onError(String code, String msg, boolean fatal);  // fatal=false → Factory 走降级链
}
```

### 3.2 B1 通道（工作量最小）

`PipelineSpeechChannel` = 现有 `SttService` + `TtsService` 的**包装**，不改内部逻辑（R19：禁止改 B1 主干，防回归）。回调直接映射现有 SDK 事件（`recognizing`→onPartial、`recognized`→onFinal、`SpeakTextStream` 分片→onAudioChunk）。

### 3.3 B2 通道（先验证，再写代码）

**S0 连通脚本优先于任何 B2 代码**。凭据与区域未知（v0.11 §5 实测：gpt-realtime 家族在 southeastasia 无部署，APAC Global Standard 仅 southindia ✅），所以先用一次性脚本（不进主线，`src/test` 或 `main` 方法均可，~100 行 OkHttp WS）回答 V9 的 7 个子问题：

| 脚本要回答 | 判据 | 不通的后果 |
|---|---|---|
| ① deployment 能否建 + endpoint 可达 | `session.created` 收到 | B2 无法本地测 → S5 只做抽象平移，B2 留开关关闭（demo 仍可交付，A/B 缺一组数据） |
| ② 实际路由 region + 往返 RTT | 打印 TLS 对端 + 首事件耗时 | RTT >200ms → 打断体验数据要标注"跨境路由下"（R18） |
| ③ 一段 10s 英文音频 → 是否收到 `response.audio.delta` | 解码后能播 | 不通 → 全废 |
| ④ `input_audio_transcription` 是否有 **partial** 事件 | 事件名清单 | 无 partial → 字幕只有 FINAL（R17），A/B 该项直接判 B1 胜 |
| ⑤ `turn_detection.silence_duration_ms` 能否配到 **5000** | 回读 session 配置 | 不能 → B2 答完判定与 story 5s 不一致，记录偏差值（V9-⑤） |
| ⑥ instructions 装 6 题 plan + brief 后还剩多少 token | 用量字段 | 余量 <音频预算 → 裁剪策略要更激进（§16 顺序） |
| ⑦ 并发第 2 路是否被配额拒 | 连开 2 个会话 | 拒 → `b2-max-concurrent-sessions` 调 1 |

**S0 通过才写 `RealtimeSpeechChannel`**，且只实现用到的事件子集（`RealtimeProtocol` 常量：`session.update/created`、`input_audio_buffer.append`、`conversation.item.input_audio_transcription.completed`、`response.create`、`response.audio.delta`、`response.audio_transcript.delta`、`response.done`、`speech_started`、`error`）。**未知事件只记 metric，不抛异常**（R15 向前兼容）。

### 3.4 切换与降级

- 入口：`POST /session` 带 `speechMode=B1|B2`（仅当 `interview.speech.allow-client-override=true`）；非法值回落 `default-mode`；响应回显**实际生效**模式。
- 首帧必发 `SPEECH_MODE{mode, reason}`；前端徽标常驻可见。
- 降级链：`azure.realtime.enabled=false` / 建连失败 / 配额超限 / 会话异常 → **同 session 切 B1** + `reason` + 落 `speech_mode_note`，面试不中断，本轮重发当前 QUESTION。混合会话在 A/B 分组里单独标注，不入任一组均值。
- B2 下前端**关闭本地 VAD 打断**（改服务端 `speech_started` 主导），徽标提示，避免用户以为打断坏了。

---

## 4. 简化 review（demo 版）与 VCC-1170 的关系

### 4.1 demo 版内容（用户要的"简单评价"）

| 字段 | demo 版 | 完整版（v0.11 §7.3） |
|---|---|---|
| `headline` / `summary` | ✅ 各 1 句 | 同 |
| `overall_score` | ✅ 各维均值（代码算，非 LLM 给） | 同（五维均值） |
| `dimensions` | 🔻 **3 个**：answer_relevance / answer_structure / specific_examples | **固定 5 个**（+problem_solving/communication） |
| `moves` | 🔻 **2 条** | **恰好 3 条**、动词开头、绑低分维 |
| `reframes` | 🔻 **1 条**（含 `what_you_said` 代码截取 + `say_it_like_this`） | ≤3 条 |
| `worked_well` | 🔻 1 条逐字引用 + `source_seqs` | ≤3 条 |

### 4.2 存储与契约：**复用同一张表同一批列，不新建结构**

`interview_report` 的 `dimensions`/`moves`/`reframes`/`worked_well` 都是 JSONB，demo 少填几条即可，**不改 DDL、不改 `ReportVo`、不改前端渲染分支**（数组按长度渲染）。这样升级到完整版只是"多要几条 + 校验规则变严"，零迁移。

> **必须如实声明**：demo 版 review **不满足** VCC-1170 AC2（五维）/AC3（恰好 3 moves）/AC6（≤3 reframes）/AC7（≤3 quotes）。它是链路验证产物，不是 story 验收产物。测试文档里对应用例（TC-1170 系列）在 demo 阶段应标 **PARTIAL/未覆盖**，不得标通过。

### 4.3 报告输入（竖切简化点）

- demo：`end` 时按 `session_id` 取**全部** `transcript_segment`（按 seq）直接进 report prompt。6 题×2 追问 ≈ 18 轮，文本量远小于 128K 预算。
- 跳过滚动总结（§7.2）与 5min 窗口调度；`summary_task` 投递语句**保留但不消费**（表照建、Worker 后补）。
- 报告仍走 `response_format` JSON + 原文接地 substring 校验 + 不匹配重试一次再丢弃（R12 不豁免）。
- B2 会话的报告须标注引用可信度：候选人原话来自 `transcript_source=REALTIME_MODEL`（模型自转写，非 ASR 级）——"逐字引用"在 B2 的口径是"逐字引用**模型转写**"（R17）。

---

## 5. 实施步骤（S0–S5，每步可演示）

| S | 内容 | 产出/演示判据 | 映射 v0.11 |
|---|---|---|---|
| **S0** | 环境 + **两个前置核实**：① V1/R20——SE Asia 能否建 gpt-4o/4o-mini deployment；② §3.3 的 B2 连通脚本（7 问） | 一张结论表：模型基线是否要换、B2 是否可测。`mvn -o package` 空骨架过（V4） | V1/V4/V9 |
| **S1** | 骨架：pom/yml/`V1__init.sql`（8 表含 speech_mode/transcript_source）/docker-compose + 前端单页采 PCM + ticket + 音频 WS + B1 STT 字幕 | **能看见实时英文字幕并落 `transcript_segment`** | M1 |
| **S2** | 文档解析（Tika，方案 A）+ JD/resumeText 入库 + `PlanService`/`PlanValidator`（3s×3、schema 硬校验、INVALID_JOB）+ PLAN_STATUS + Start gating | **题目里出现简历的真实公司/项目/技术栈**（这就是"大模型知道这部分知识"的可验证证据） | M2 + §2 |
| **S3** | B1 对话闭环：`LlmClient` SSE + `TtsService` + 编排器（opening/≤2 追问/澄清 rephrase 不计/closing）+ barge-in + AI_STATE + 状态机/心跳 | **能和 AI 完整面试一场，能打断，自动切题，自然收尾** | M3 |
| **S4** | 简化 review（§4）+ `end` 流程 + report 占位/异步/REPORT_READY + review 页 + 模式徽标 | ✅ **整个模拟面试链路走通**（录入→出题→语音对话→评价），一份可读 review | M4（裁剪版） |
| **S5** | 双轨：`SpeechChannel` 抽象平移（B1 零逻辑改动）+ `RealtimeSpeechChannel`（S0 通过才做）+ Factory 降级链 + `speechMode` 入参/`SPEECH_MODE` 帧 + A/B 打点与记录表 | **同一套话术在 B1/B2 各跑一场，指标表填得出数** | M5 |

依赖顺序（硬约束）：`S0 → S1 → S2 → S3 → S4 → S5`。**S5 必须在 S3 之后、且不与 S3 并行**（R19：B2 复用 S3 的编排守卫与落库，只做通道替换；并行做会让两套都半成品）。S0 与 S1 可并行（S0 是一次性脚本）。

---

## 6. "看哪个效果好"——demo 版最小 A/B 记录

完整方法见 `backend-design-overview.md` §18（成对跑、录音回放、≥5 场 + ≥20 组、12 项客观 + 4 项主观）。demo 阶段先落这张**最小表**，每场一行：

| 字段 | 口径 |
|---|---|
| sessionId / speech_mode / speech_mode_note | 分组真相（DB 已有列） |
| 模型 ID + api-version + 实际路由 region | B2 必填，否则数据不可解释 |
| 建连→可对话耗时 | WS 建立到 opening 首帧 |
| 答完→AI 开口 | 5s 判定触发 → 第一个下行音频块（B1 含 TTS 合成、B2 含模型生成，**口径差异要注明**） |
| 字幕首现 | 语音结束 → 第一条候选人文本上屏（B2 若无 partial，此项直接判 B1 胜） |
| 打断静音耗时 | 开口 → 前端停止出声，目标 ≤500ms |
| 追问上限符合 | `follow_up_count ≤ 2` 且第 3 轮必为 next —— **两侧都必须 100%，B2 违反 = 实现 bug 不是模型问题** |
| 照读一致率 | `QUESTION.text` 与口播/`audio_transcript` 是否一致（B2 的前缀污染率是真实成本） |
| 候选人转写质量 | 对固定话术人工标注算 WER（B2 >15% 直接影响报告引用可信度） |
| 单场成本 | 音频时长 + token；**单价必须 Portal 核实，估算不可用于决策** |
| 主观一句话 | 打断自然度 / 机器感（音色不同源：JennyNeural vs alloy，**不能当管线差异读**） |

三条提前声明的失真源（§18.6）：音色不同源、B2 无 PhraseList 热词、跨境 RTT。结论判据不是"哪套赢了"，而是**数据齐备且可复现**；选型权重归产品（Q19）。

---

## 7. 要新建/改动的文件清单

**新增（后端）**
```
web/DocumentController.java            # §2.2 解析即回填（无状态）
web/vo/ParsedDocVo.java
speech/SpeechChannel.java              # §3.1
speech/SpeechChannelListener.java
speech/SpeechChannelFactory.java       # 模式选择 + 降级链
speech/PipelineSpeechChannel.java      # B1 包装（S5 平移）
speech/RealtimeSpeechChannel.java      # B2（S0 通过才写）
speech/RealtimeProtocol.java           # 事件名常量
ai/RealtimeInstructions.java           # 32K 预算内组装
report/DemoReportBuilder.java          # 简化 review（§4），仍走原文接地校验
src/test/.../RealtimeConnectivityIT.java  # S0 连通脚本（不进主线）
```
**新增（前端，`resources/static/`，单页原生 HTML）**
```
index.html          # 录入（上传+粘贴双通道）/ setup check / 面试页 / review 页 / 模式选择 + 徽标
pcm-worklet.js      # 48k→16k 降采样 PCM16（40ms/1280B）
interview-client.js # WS 收发、播放队列、本地 VAD（B2 下禁用）、字幕、SPEECH_MODE 处理
```
**改动（后端）**
```
InterviewAudioHandler   # 不再直接持有 SttService，改持 SpeechChannel（S5）
ConversationOrchestrator# 出声走 channel.speak()/cancelTurn()；**不出现 mode 分支**
PromptTemplates         # 增 realtime instructions 模板与 "read exactly" 指令
application.yml         # 增 §2.4 document 块 + multipart；确认 azure.realtime.* / interview.speech.* 已存在
pom.xml                 # 增 tika-core + tika-parsers-standard-package（版本以官方当前版为准）
V1__init.sql            # 无新增列（v0.11 已含 speech_mode/speech_mode_note/transcript_source）
```
**前端硬门槛**：`getUserMedia`/`AudioWorklet` 只在 HTTPS 或 localhost 可用 → demo 用 `http://localhost:9090` 直接访问；局域网手机测试要自签证书。

---

## 8. 未决与需回填设计文档的偏差（不捏造、不擅自定稿）

| # | 事项 | 状态 |
|---|---|---|
| **D1** | **文件上传是 story 基线外的新增能力**：VCC-1167 只有 JD 粘贴文本框 + `career_profile.resumeText` 字段，没有任何"上传简历文件"的 AC。本方案按你的指示实现，但需回填 v0.11 §2.2/§6.1（新增解析接口）并让产品确认是否进生产 | 待你批准回填 |
| **D2** | 简历 = PII。方案默认**不存原文件**（只回文本），与决策 #9"不存录音"同取向；若产品要留原件/留解析日志，属新增留存策略 + 合规评审（PDPA 语境，用户主说英文/新加坡本地） | 待产品 |
| **D3** | **R20 未解**：gpt-4o/4o-mini 在 SE Asia 的目录状态存疑 → 影响 plan/converse/classify/report **四处** deployment。S0 第一件事就是核实；若不可用，换型号要重标 prompt 与成本（属选型变更，需确认） | 🔴 阻塞 S2/S3 基线 |
| **D4** | **V13（新增）**：Tika × Spring Boot 4 兼容性与依赖体积未验证 | S1 首日验 |
| **D5** | **V14（新增）**：`max-chars: 20000` 是占位值。真实上限应由 L1 prompt token 实测反推（简历全文进 plan prompt 的成本 vs 截断后 brief 质量损失） | S2 实测 |
| **D6** | 简化 review 不满足 VCC-1170 完整 AC（§4.2）。demo 阶段相关用例标 PARTIAL/未覆盖，**不得对外宣称 story 已验收** | 口径声明 |
| **D7** | B2 若 S0 不通：demo 只有 B1 可跑，A/B 缺对照组。此时 S5 仍做抽象平移（为后续留口），但 §18 实验无法执行 → 需与产品确认"是否接受只有纸面对比" | S0 结论决定 |
| **D8** | 滚动总结跳过（§4.3）是范围裁剪，非设计变更。补 Worker 时不改表 | 后续补 |

---

## 9. 开工首日 checklist（按序，全绿才进 S1）

```
[ ] 1. mvn -o package 空骨架能过（V4：Boot 4.0.9 + mybatis-plus-boot4 + redisson；不过则降 3.5.x 并记录）
[ ] 2. Portal 建 deployment：gpt-4o / gpt-4o-mini 在 southeastasia 是否可用（D3/R20）→ 结论写进 §17 第一行
[ ] 3. docker compose up：PG + Redis 起；Flyway V1 建 8 表成功（含 speech_mode / transcript_source）
[ ] 4. localhost:9090 打开测试页，麦克风权限 + mic check 通过（AudioWorklet 在 http://localhost 可用）
[ ] 5. Tika 解析一份真实 PDF 简历 → 文本质量肉眼检查（双栏/扫描件是否可读）（V13/D4）
[ ] 6. B2 连通脚本（§3.3 七问）跑一遍 → 出结论表，决定 S5 是否含 RealtimeSpeechChannel（D7）
[ ] 7. 确认 .env 里 AZURE_REALTIME_ENDPOINT / DEPLOYMENT_NAME_REALTIME 是否填得出（填不出 → enabled 保持 false）
```

---

### 附：与既有文档的关系

| 文档 | 本文与它的关系 |
|---|---|
| `backend-design-overview.md` v0.11 | **唯一契约真相**。本文只做范围裁剪与实施排序；表结构、WS 帧、类名、配置键全部沿用，不另立口径 |
| `speech-architecture-comparison.md` v1.0 | B1/B2 纸面对比与成本量级来源；其"B1 先行 + B2 只做 spike"的建议**已被双轨决策推翻**，实测后要回填"实测结论"章节（§18.5） |
| `voiceprint-feasibility.md` v1.0 | 无关本文（声纹服务已退役，demo 不做） |
| `test-verification-plan.md` v0.1 | **尚未加 speechMode 维度**，S5 前需按 §6 指标补用例（本轮未改，等你批准） |
| `demo-architecture.drawio` | 已同步到 v0.11：新增页 **⑧ 语音双轨 B1/B2**，Azure 容器改为 B1/B2 分栏 + R20 预警，⑥ 存储页补 `speech_mode`/`transcript_source`；几何校验通过（8 页无重叠/越界/悬空连线） |
