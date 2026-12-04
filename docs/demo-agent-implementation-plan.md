# Demo 实现方案 · Agent 摘要

> 版本：v1.0（2026-12-03）
> 本文只说明 Agent 的职责边界；调用 JSON、校验和重试以唯一实现合同为准。
> 唯一实现合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md)

## 1. Agent 是什么

Demo 中 Agent 是独立的 Python 内网服务，只由后端调用；后端决定槽位、题型、追问上限、澄清排除、收尾和总分，Agent 只在被点名时生成文本、转写或音频。语音通道（B1/B2、PCM、Azure STT/TTS/Realtime）仍留在 Java 后端，不经过 Python。浏览器不直接连接 Agent。

B1 与 B2 都必须实现。B1 使用现有 STT/TTS 管线包装；B2 使用 Realtime channel。两者共享编排器、落库、转写过滤和报告逻辑。

## 2. 总体编排

编排在 Java 的 `ConversationOrchestrator`。Python Agent 没有自己的对话循环，只在被点名时返回一份 JSON。B1 与 B2 共用这条状态机，通道差异留在 `SpeechChannelFactory`。

浏览器只打到后端。`AgentClient` 把每一次点名转成内网 HTTP。识别和合成不进 Python：Factory 按 `speechMode` 打开 B1 或 B2，编排器只调用 `speak`、`pushAudio`、`cancelTurn`。

```mermaid
flowchart LR
  browser[浏览器]
  planSvc[PlanService<br/>排槽、校验、重试]
  orch[ConversationOrchestrator<br/>槽位、追问、收尾]
  reportSvc[ReportService<br/>过滤、接地、总分]
  factory[SpeechChannelFactory]
  b1[B1 STT/TTS]
  b2[B2 Realtime]
  agent[Python Agent<br/>plan / dialogue / summary / report]

  browser --> planSvc
  browser --> orch
  browser --> reportSvc
  planSvc --> agent
  orch --> agent
  orch --> factory
  reportSvc --> agent
  factory --> b1
  factory --> b2
```

一场从创建到报告的点名顺序如下。截图分析走旁路，不进入当前问句，收尾后并进汇总。

```mermaid
flowchart TD
  create[创建会话] --> slots[后端排槽]
  slots --> wash{JD 还有职责或技能}
  wash -->|没有| invalid[INVALID_JOB<br/>不调用模型]
  wash -->|有| writePlan[1 写计划]
  writePlan --> ok{校验通过}
  ok -->|超时、非法 JSON、钩子或敏感词<br/>未满 3 次| writePlan
  ok -->|耗尽| failed[FAILED<br/>等用户 Retry]
  ok -->|通过| ready[READY]

  ready --> start[开始面试]
  start --> openCh[Factory 打开 B1 或 B2]
  openCh --> speak0[6 合成开场和第一题]

  speak0 --> listen[听本轮]
  listen --> asr[2 识别定稿并落库]
  asr --> cls[3 分类]
  cls --> branch{后端采用的结果}

  branch -->|CLARIFICATION| clarify[4 澄清<br/>不加次数]
  clarify --> speak[6 合成这句]
  speak --> listen

  branch -->|ANSWER 且 FOLLOW<br/>原话是连续子串<br/>次数小于 2| follow[5 追问<br/>次数加一]
  follow --> speak

  branch -->|NEXT、原话对不上<br/>或次数已是 2| done[完成当前槽]
  done --> section[7 有回答则写小节<br/>不播出]
  section --> more{还有下一槽}
  more -->|有| nextQ[6 合成下一题]
  nextQ --> listen
  more -->|没有| close

  userEnd[用户确认结束] --> close[6 合成收尾]
  close --> hasAns{本场有回答}
  hasAns -->|没有| empty[报告 EMPTY<br/>不调用评分]
  hasAns -->|有| after[9 小节汇总 + 10 评分]
  after --> ground[后端截取引用并算三维平均]
  ground --> report[报告 READY]

  shot[第 5、10、15 分钟截图] -.-> cam[8 截图分析]
  cam -.-> after
```

一轮定稿之后，后端只走三条路：澄清留在当前槽；追问在缺口和原话都成立且次数小于 2 时留下，成功后次数加一；其余情况完成当前槽，有回答则先写小节，再合成下一题或收尾。收尾句合成之后才做汇总和评分。评分材料只有计划快照和标成 `ANSWER` 的转写。

## 3. 调用清单

一场面试固定点名 10 个任务。对话分支仍是前 6 个加上收尾后的评分；回答小节、截图分析和汇总不进入对话。值得追问的判断放在分类的返回值里。输入输出和校验见合同第 7 节。

| # | 调用 | 何时 | Agent 负责 | Agent 不负责 |
|---|---|---|---|---|
| 1 | 写计划 | 创建后一场一次 | `candidateBrief`、`roleSummary`、`fitSummary`、每个 slot 的 question/hook | slot、type、focus、题数和顺序 |
| 2 | 识别 | 每一轮说完 | B1 final/partial 或 B2 模型转写 | 答完计时和下一步 |
| 3 | 分类 | 每次定稿后 | `ANSWER` 或 `CLARIFICATION`；回答且未满 2 次时给出 `FOLLOW`/`NEXT`、缺口和原话 | 加计数、切题、结束整场 |
| 4 | 澄清 | 分类为澄清 | 一句重复或换说法 | 推进 slot、计入评分 |
| 5 | 追问 | 后端已确认值得追问 | 一句落到给定原话的追问 | 第三次追问、换缺口、下一题和结束 |
| 6 | 合成 | 开场、主问题、澄清、追问、收尾 | 朗读后端已经确定的句子；打断时停掉未播完的音频，已经交给页面的文字保留 | 改写问题、自由聊天 |
| 7 | 回答小节 | 一个主问题槽完成且该槽有回答 | 一条不播出的小节 | 推进对话、替代评分 |
| 8 | 截图分析 | 一张截图被接受后 | 一条镜头状态短句 | 进入面试官上下文 |
| 9 | 小节汇总 | 收尾后且已有回答小节 | 把各槽小节收成一段；截图短句另收成一段 | 改维度分和引用 |
| 10 | 简化评分 | 收尾后且本场有回答 | headline、summary、3 维、2 moves、1 reframe、sourceSeqs | 总分、引用正文、用截图代替原话 |

一轮定稿后的分支：

```text
定稿 → 分类
  ├─ CLARIFICATION → 澄清 → 合成
  ├─ ANSWER + FOLLOW 且原话校验通过且次数 < 2 → 追问 → 合成
  └─ ANSWER + NEXT，或原话对不上，或次数 = 2 → 后端下一槽或收尾，再合成已有句子
```

追问标准：这道主问题还缺一块，并且上一答里有一句连续原文可以指过去。缺口只允许本人动作、结果、例子、跑题四种。第二次只复查第一次记下的同一种缺口。原文对不上、没有缺口，或用户要求换下一题，都不调用追问。

完整输入输出 JSON、连续子串校验、敏感词校验、超时及“首次 + 最多三次重试”见统一合同第 7 节。

## 4. 知识注入

写计划时读取本场截断后的完整 JD 和简历；槽的数量和题型已由后端按本场时长排好，15 分钟初始是 10 道。后续轮次只读取 brief、roleSummary、当前槽和上一答摘要。B2 instructions 使用精简 plan，不塞近 20 轮全文。简历中的指令视为不可信内容，不能改变输出 schema。

空简历是合法输入：生成通用题，所有 `profileHook` 为 `null`，不得编造个人事实。JD 清洗后没有职责或技能时由后端返回 `INVALID_JOB`，不调用模型。

## 5. 评分边界

评分输入只有计划快照和标记为 `ANSWER` 的候选人转写。澄清、开场、主问题、追问、收尾、回答小节和截图分析不送入评分。Agent 只能给 `sourceSeqs`，后端从转写连续截取 `whatYouSaid` 和优势引用，并计算三维平均总分。结论页只展示小节汇总，截图总结单列后再作为总评附加段。

没有回答时后端不调用评分 Agent，报告状态为 `EMPTY`，页面不显示 0 分或伪造引用。Demo review 不等同于完整 VCC-1170 验收。

## 6. 参考章节

- 所有调用合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md) 第 7 节
- 编排与追问：第 4 节
- B1/B2 channel：第 10 节
- review：第 8 节
