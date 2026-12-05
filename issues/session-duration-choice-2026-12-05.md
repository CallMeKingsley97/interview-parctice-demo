# 设置页选择本场面试时长

> 日期：2026-12-05
> 范围：`interview-parctice-demo` 的设置页、创建会话请求、`SessionService.create`。不改 `vcc/`，不加表、不加列、不加 Flyway 脚本。
> 结论：时长在创建会话时由前端传入，写入已有的 `interview_session.duration_ms`。倒计时、收尾窗口、初始题数和续题上限都读这一列。Agent 不接收时长，也不负责计时。

## 现状

`application.yml` 里 `interview.session.duration-ms` 是 `900000`，也就是 15 分钟。`SessionService.create` 创建每一场时都抄这个值：

- `session.durationMs`
- `configSnapshot.durationMs`
- `questionCount`，经 `QuestionBudget.initialCount(durationMs, minQuestions=6, questionSeconds=90)`

创建请求 `CreateSessionRequest` 没有时长字段。前端 `createSession` 只提交职位、公司、JD、简历、题型、语言、语音模式、文字模型、B2 线路和摄像头。

落库之后，这三处已经按本场的 `durationMs` 工作，不用再改：

| 位置 | 行为 |
|---|---|
| `SessionService.start` | `POST /start` 返回本场 `durationMs` |
| 面试页 | `startedAt + durationMs` 做倒计时，到 0 停在 `0:00` |
| `ConversationOrchestrator.scheduleWrapUp` | 开场后 `durationMs - wrapUpMs` 打开收尾窗口。`wrap-up-ms` 仍是 90000 |
| `ConversationOrchestrator.extendInterview` | 用本场时长算续题上限，未到上限且窗口未开就补 1 题 |

题数公式保持 `QuestionBudget` 现有实现：

```
初始题数 = max(6, durationMs / 90 秒)
续题上限 = max(初始题数, durationMs / 40 秒)
```

`PlanGenerationService` 把已经算好的槽交给 Agent。`PlanRequest` 只有职位、公司、JD、简历、语言和 `slots`。Agent 按槽写题面。

## 页面

设置页在题型前面加一项「面试时长」。可选 10、15、20、30 分钟，默认 15。页面提交整数 `durationMinutes`，不提交毫秒。

| 分钟 | `durationMs` | 初始题数 | 续题上限 |
|---|---|---|---|
| 10 | 600000 | 6 | 15 |
| 15 | 900000 | 10 | 22 |
| 20 | 1200000 | 13 | 30 |
| 30 | 1800000 | 20 | 45 |

10 分钟刚好落到最少 6 题。短于 9 分钟仍会被 `min-questions: 6` 托成 6 题，所以这一版不开放 5 分钟。`min-questions`、`question-seconds`、`min-question-seconds`、`wrap-up-ms` 都不改。

文案说明：时长决定倒计时和大约会问多少道主问题；追问留在当前题里，不另占时长。中英文各加一条，放在 `messages.ts`。

## 请求

`CreateSessionRequest` 增加可空的 `Integer durationMinutes`。

| 入参 | 落库 |
|---|---|
| 不传，或 `null` | 仍用 `interview.session.duration-ms`（900000），初始 10 题 |
| `10`、`15`、`20`、`30` | 分钟 × 60000，写入 `duration_ms`，并按上表算 `question_count` |
| 其他整数、0、负数 | `400`，`INVALID_ARGUMENT`，消息写明只接受这四个值 |

允许的分钟数放在后端一处常量里，前端选项引用同一组数字。配置文件里的 `duration-ms` 继续作为缺省值，不把它改成可选项列表。

`duration_ms` 列已在 `V1__init.sql`，类型 `BIGINT NOT NULL`。这一版只改写入的值。

## 创建时写入

`SessionService.create` 在插会话之前算出本场毫秒数，然后三处使用同一个数：

1. `session.setDurationMs(chosenMs)`
2. `QuestionBudget.initialCount(chosenMs, ...)` 得到 `questionCount`
3. `configSnapshot` 里的 `durationMs` 改成 `chosenMs`。现在快照直接写 `properties.session().durationMs()`，要和会话行一起改，避免快照仍是 15 分钟

计划行的 `questionCount` 继续用这次算出的初始题数。事务提交后的计划生成仍读会话上已经落下的 `questionCount`，槽列表变长或变短，Agent 接口不变。

开场之后不能改时长。计划、收尾预约和倒计时都在创建或开场时取了快照。设置页在检查页点「修改职位」回到设置时，按现在的流程重新创建一场，新时长随新请求生效。

## 不用改的链路

- 面试页倒计时继续用 `POST /start` 返回的 `durationMs`。
- `scheduleWrapUp` 和 `extendInterview` 已经优先读 `session.durationMs`。
- Agent 的 `PlanRequest`、计划提示、分类、追问、评分都不加时长。口播里报出的题数仍是开场时的 `totalSlots`，那是后端排好的槽数。
- 摄像头截图仍是第 5、10、15 分钟。10 分钟的场次只会碰到前两个点；20 和 30 分钟的场次在第 15 分钟之后不再截。前端 `SNAPSHOT_MINUTES`、后端 `snapshot-minutes`、Agent 的 `MinuteMark` 这一版保持 `5 | 10 | 15`。
- 预览跳转 `preview.ts` 里面试页仍用 15 分钟，它不走创建接口。

## 改动位置

| 层 | 文件 | 改动 |
|---|---|---|
| 前端状态 | `frontend/src/state/session.tsx` | `FormState` 增加 `durationMinutes`，默认 15。`submit()` 放进创建请求 |
| 前端请求 | `frontend/src/api/endpoints.ts` | `createSession` 入参加 `durationMinutes` |
| 前端页面 | `frontend/src/screens/SetupScreen/SetupScreen.tsx` | 题型前加四选一，变更走现有 `setField` |
| 文案 | `frontend/src/i18n/messages.ts` | 标题、四个选项、一句说明 |
| 后端请求 | `CreateSessionRequest` | 可空 `durationMinutes` |
| 后端创建 | `SessionService.create`、`configSnapshot` | 校验白名单，用选中的毫秒数写会话、题数和快照 |
| 测试 | 后端创建会话测试 | 见验收 |

## 验收

- 不传 `durationMinutes`：`duration_ms = 900000`，`question_count = 10`，和现在一致。
- 传 `10`：`duration_ms = 600000`，`question_count = 6`。计划槽数是 6。开场响应的 `durationMs` 是 600000，页面倒计时从 10:00 开始。收尾窗口在开场后 8 分 30 秒打开。
- 传 `20`：初始 13 题，上限 30。传 `30`：初始 20 题，上限 45。
- 传 `5`、`25`、`0`：创建失败，400，会话行不插入。
- 开场后的续题仍看本场 `durationMs` 算出的上限，不看配置文件里的 900000。
- Agent 计划请求体里没有时长字段。
