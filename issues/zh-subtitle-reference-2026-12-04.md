# 英文字幕下的中文参考

> 日期：2026-12-04
> 范围：面试页字幕、计划槽、澄清与追问、开场和结束
> 结论：中文跟在面试官英文句子下面，只用于显示。口播、评分、分类继续只用英文。候选人转写这一轮不译。

面试语言保持 `en-US`。右上角「中文」继续只切换页眉、按钮和阶段说明。中文参考单独开关，界面语言是中文时默认打开。关掉开关只隐藏字幕，不改事件。

## 放在哪

页面空，是因为主区域垂直居中，字幕又被 `max-height: min(38vh, 320px)` 卡住。截图里的四句已经接近 320px。每句下面再加一行中文，大约再要 150px。这块高度在球体和底栏之间，常见笔记本放得下。视口高度不超过 760px 时，主区域已经改成顶端对齐，没有固定上空白。

采用的放法：

- 英文保持 `.ai-line` 的字号和字重。中文用更小、更淡的一行，紧挨在对应英文下面。
- `.stage-main` 占满网格中间那一截。球体保持自然高度。字幕区吃掉剩下的高度，并在内部滚动。这样用掉的是球体和底栏之间的空白。
- 矮屏不另做一条固定中文带，多出来的行跟现有字幕一起滚。

不采用左右分栏。字幕列宽是 `min(40rem, 100%)`，拆开后英文问题会变窄。也不把译文放到球体上方。

## 中文跟着哪条事件走

面试官句子不是都走 `AI_TEXT`。主问题和追问只发 `QUESTION`，开场、澄清、结束只发 `AI_TEXT`。中文必须挂在实际创建那一行的事件上。

| 句子 | 现在谁发出 | 英文字段 | 中文从哪来 |
|---|---|---|---|
| 开场 | `publishAiText(OPENING)` | `buildOpeningText` | 同一处写死的中文模板，职位名和题数照英文插 |
| 主问题 | `publishQuestion(QUESTION)` | `PlanSlotView.question` | 计划槽上的 `questionZh`，开场时已经落库 |
| 下一题 | `publishQuestion(QUESTION)` | 下一槽的 `question` | 同槽的 `questionZh` |
| 追问 | `publishQuestion(FOLLOW_UP)` | Agent `text` | 同一次返回里的 `textZh`，只放事件，不改槽里的原题 |
| 澄清 | `publishAiText(CLARIFICATION)` | Agent `text` | 同一次返回里的 `textZh` |
| 结束 | `publishAiText(CLOSING)` | 写死的英文 | 同一处写死的中文 |
| 候选人 | `USER_TRANSCRIPT` | 识别文本 | 这一轮不译 |

`speak()` 仍只接收英文字符串。`QUESTION.text` 与口播保持完全相同。中文用新的可选字段 `referenceZh`，不放进 `text`。

`referenceZh` 缺失、空白或开关关闭时，页面只显示英文，这一轮照常进行。中文失败不让计划失败，也不让澄清或追问失败。

## 字段怎么加

事件负载增加可选字段，必填字段不动：

- `AI_TEXT`：`kind`、`text`、`final`，另加 `referenceZh`
- `QUESTION`：现有字段不动，另加 `referenceZh`
- `USER_TRANSCRIPT` 不加

前端 `ServerEvent.payload` 已是宽松对象，多一个字段不会被丢掉。后端 Jackson 对未知字段是忽略的，所以 Agent 返回了中文、Java DTO 却没声明时，中文会在反序列化时消失。下面几处要在同一次改动里加上可选字符串：

- `EventPayloads.AiText`、`EventPayloads.Question`
- `AgentDtos.SlotOutput`、`AgentDtos.TextResponse`
- Agent 的 `PlanSlotOutput`、`TextResponse`
- `contracts/agent/v1/plan.response.json`、`clarify.response.json`、`follow-up.response.json`

`textZh` 放在属性里，不放进 `required`。Pydantic 的 `extra="ignore"` 会丢掉模型上没有的字段，所以模型类必须声明 `textZh: str | None = None`。空白按 `profileHook` 的做法收成 `null`。

`TextResponse` 同时被澄清和追问使用。小节和截图用的是别的响应类型，不要为了中文去改它们。

计划槽要落库，因为题目是开场之后才念的，不能只留在当次 Agent 响应里。

- Flyway 新迁移：`interview_plan_slot.question_zh TEXT NULL`
- `PlanSlotEntity`、`PlanSlotView`、`PlanService` 写入、`PlanQueryService.listSlots` 读出
- `PlanValidator` 继续只校验英文 `question` 是不是问句、有没有敏感词。中文不走英文问句规则，避免被拒

澄清和追问的中文要穿过 `TurnOutcome`。现在这个记录只有 `promptText`，`TurnProcessor` 取 `.text()` 之后中文就没了。给 `TurnOutcome` 加 `referenceZh`，三条工厂方法都带上。`speakOutcome` 发 `AI_TEXT` 或 `QUESTION` 时写入 `referenceZh`，`speak()` 仍用 `promptText`。

开场模板现在是：

```text
Welcome. Let's begin the interview for the {jobTitle} role. I will ask you {n} questions. Please answer in English.
```

中文模板用同一组插值。职位名保持用户录入的原文。结束句同样一对静态文案，不调用模型。

提示词只加一句要求：`question` / `text` 仍是英文口播；`textZh` 是给候选人看的一句简体中文，不扩写、不给示范答案。计划、澄清、追问都放在现有那一次 JSON 里。分类、小节、汇总、截图、评分的提示词不改。写计划、澄清、追问的模型超时仍是 2.5 秒，不要为中文再打一趟翻译请求。

## 页面

`TranscriptLine` 增加可选 `referenceZh`。`appendAi` 在同一 `turnId` 替换英文时，同时替换中文。现在若上一行英文与新文本相同会直接返回，后到的中文会被丢掉。题目路径只发一次 `QUESTION`，暂时碰不到；替换分支仍应把后到的 `referenceZh` 合并进去。

渲染：

- 面试官行包一层。英文用现有 `.ai-line`。中文节点 `aria-hidden="true"`。字幕容器是 `role="log"` 且 `aria-live="polite"`，中文若留在播报节点里，读屏会把参考再读一遍。
- 候选人行保持浅色英文，不加中文。
- `.transcript` 去掉 320px 上限，在主区域剩余高度里滚动。`.stage-main` 作为网格中间行需要 `min-height: 0`，字幕容器 `flex: 1; min-height: 0`，否则高度不会缩进视口，底栏会被顶出去。
- `preview.ts` 里那四句写上 `referenceZh`。预览页不走后端，不写这里就看不到效果。

开关放在面试页语言开关旁边，文案进 `messages.ts` 的中英两套。默认值：`locale === "zh"` 时开。不把这个含义塞进现有的 English / 中文按钮。

## 明确不动

- 创建会话的 `language: "en-US"`
- `speak()`、TTS、B1 打断后保留的英文
- B2 `RealtimeInstructions` 里拼进去的英文题目。中文若进这段指令，实时模型可能念出中文
- 分类请求、转写表 `transcript_segment.text`、评分请求里的题目和回答
- 报告页、候选人临时转写。临时帧在 `final` 之前会改写同一行，这一轮不译

## 改动落点

| 层 | 文件 | 改什么 |
|---|---|---|
| 合同 | `docs/demo-implementation-contract.md` 6.3 | `AI_TEXT`、`QUESTION` 增加可选 `referenceZh` |
| Agent | `plan.md`、`clarify.md`、`follow_up.md` | 要求返回 `textZh`，英文口播不变 |
| Agent | `contract.py` 的 `PlanSlotOutput`、`TextResponse` | 可选 `textZh` |
| Agent | 三个 `*.response.json` | 声明 `textZh`，不列入 `required` |
| 后端 | `AgentDtos.SlotOutput`、`TextResponse` | 可选字段，避免被忽略 |
| 后端 | `V2__plan_slot_question_zh.sql`、`PlanSlotEntity`、`PlanSlotView`、`PlanService`、`PlanQueryService` | 主问题中文落库并在念题时读出 |
| 后端 | `TurnRegistry.TurnOutcome`、`TurnProcessor` | 澄清和追问把 `textZh` 带出 |
| 后端 | `ConversationOrchestrator` | 开场、结束写静态中文；`publishAiText` / `publishQuestion` 带上 `referenceZh`；`speak` 仍只用英文 |
| 前端 | `reduce.ts`、`InterviewScreen.tsx`、`app.css`、`preview.ts`、`messages.ts` | 行模型、句下参考、高度、预览文案、开关 |
| 测试 | `reduce.test.ts`、Agent schema 测试、计划槽与事件帧测试 | 有中文时挂上；没有中文时英文行仍在，口播文本不变 |

## 验收

1. 界面语言为中文时，预览面试页每句面试官英文下有一行更淡的中文。候选人英文不变。圆球仍在字幕上方，底栏仍在视口内，字幕超出后只在字幕区滚动。
2. 关掉参考开关，中文消失，英文和布局不跳。
3. 真实会话里，主问题的中文来自计划槽，和口播英文对应。开场、结束不调用模型也有中文。
4. 澄清、追问的中文随当次 `textZh` 出现，不覆盖槽里的原题中文。Agent 没给 `textZh` 时，英文照常念、照常显示。
5. 音频内容与 `text` 一致。评分和分类请求里没有中文参考。
