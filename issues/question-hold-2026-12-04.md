# 当前题锁：打断之后先听完再切题

> 日期：2026-12-04
> 范围：backend 会话运行时、`ConversationOrchestrator`
> 结论：打断只停当前这一句的声音。下一题、追问、澄清要等这一题的回答收完，并且只分类一次之后才开口。

候选人还没把这一题说完，面试官就已经念下一题。打断听得出来：当前这句会停。停的是这一句的音频，不是这一题。取消声音时登记的后续开口照样执行；打断时说的话一被识别成定稿，就分类、切槽，再用新的 `turnId` 把下一题念出来。

合同里的打断是：停掉未播完的音频，文字留下，然后继续听这一轮。业务流也是开口之后回到「听这一轮」，不是切槽。

## 锁

当前题从「开始念」到「这轮回答提交」之间加一把锁。锁开着时可以听、可以出临时字幕，不可以 `speak` 下一句。

`SessionRuntime` 增加两个阶段：

| 阶段 | 含义 |
|---|---|
| `PROMPTING` | 正在念开场、主问题、追问或澄清 |
| `COLLECTING` | 正在听这一题。槽号和题目原文不变 |

再加三块状态：

- 当前题回答缓冲
- 静音计时的代次。新的转写把代次加一，过期回调直接丢掉
- 一个推迟执行的开口动作。只有开场被打断、第一题还没念时用得到

正常播完进入 `COLLECTING`。打断、以及 `TTS_END.cancelled == true`，也进入 `COLLECTING`。B1 的 `BARGE_IN` 和 B2 的 `speech_started` 仍只调用 `cancelTurn`，不在这里切槽。

## 取消声音时不再接着念

`ConversationOrchestrator.handleTtsEnd` 在 `cancelled == true` 时仍然 `takePendingSpeech`，但会开口的那个动作不执行。现在的注释写着「被打断时仍推进下一题、收尾」，这句行为删掉。

三条路：

- **开场被打断。** 「念第一题」放进推迟动作，不马上 `speak`。候选人这轮话说完并静音到期后，若主问题还没念过，再念第一题。这轮话不入库、不分类、不进评分。
- **主问题、追问、澄清被打断。** 只发 `AI_STATE=LISTENING` 和 `TURN_END(WAIT_USER)`。槽号、`currentQuestionText`、追问次数保持不变。
- **收尾被打断。** 收尾动作照旧执行，避免面试关不掉。

`TTS_END.cancelled == false` 的路径不改：念完主问题、追问、澄清之后仍是 `finishAiTurn`，进入 `COLLECTING`。

## 同一题的转写先合并，再分类一次

切槽时钟放在编排器，时长用本场 `interview.answer.silence-ms`（默认 5000）。识别器继续按同一个值断句，断句结果只进缓冲，不断槽。

`COLLECTING` 期间：

- `onPartialTranscript` 仍立刻发 `USER_TRANSCRIPT(final=false)`，页面上的临时字幕保持现在的更新方式。每次 partial 都追加进缓冲、刷新「最后有语音」的时间，并把静音代次加一。
- B1 的 `recognized` 和 B2 的转写完成也只追加进缓冲，**不**发 `final=true`，**不**调用 `TurnProcessor.processFinal`。同一次追加把代次加一，并在会话串行队列上预约一个 `silenceMs` 之后的提交。
- 提交任务执行时，代次必须仍是预约时的那一版。中间又来了 partial 或 final，旧任务直接返回。
- 代次没变，就把缓冲拼成一条，发一条 `USER_TRANSCRIPT(final=true)`，然后只调用一次 `processFinal`。澄清、追问、下一题、收尾都从这次结果出来，然后再 `speak`。

计时从「这条转写到达编排器」起算，不要在识别回调里先睡满 `silenceMs` 再交给编排器睡一遍。识别器负责断句，编排器这段是同一题的合并确认，提交比识别器的 final 再晚最多一个 `silenceMs`。

`handleFinalTranscript` 在 `PROMPTING` 期间收到的定稿同样进缓冲，不分类。这覆盖「题还在念，人已经开口」的那一段。

分类之后的结果处理保持现在的 `speakOutcome`：澄清和追问留在当前槽，下一题才推进 `currentSlotIndex`，最后一槽才收尾。提交完成前这些 `speak` 都不允许发生。

## 改动落点

| 层 | 文件 | 改什么 |
|---|---|---|
| 运行时 | `SessionRuntime` | 阶段、回答缓冲、静音代次、推迟开口。提供进入 `COLLECTING`、追加转写、作废上一代计时、取出待提交文本 |
| 编排 | `ConversationOrchestrator.handleTtsEnd` | `cancelled` 时不执行会 `speak` 的 pending。开场改推迟；主问题、追问、澄清只听；收尾仍收 |
| 编排 | `ConversationOrchestrator` 转写入口 | `COLLECTING` / 念题期间只缓冲。静音到期后拼成一条再 `processFinal` |
| 编排 | `speak` / `speakOutcome` | 缓冲还没提交时，不念下一题、追问、澄清 |
| 测试 | `SessionRuntimeTest` | 阶段切换、缓冲拼接、旧代次提交被丢弃、推迟开口只取出一次 |
| 测试 | 编排器侧新测试 | 打断主问题后不发下一题的 `QUESTION`；两段定稿在静音到期前合成一次分类；开场打断后先听完再念第一题 |

前端 `BARGE_IN`、`player.stop(true)`、按 `turnId` 丢掉已取消音频，都不改。后端不再在锁开着时发出下一题的 `QUESTION` 和 `TTS_BEGIN`，下一题就不会被念出来。

## 明确不动

- `cancelTurn` 仍只停当前 `turnId` 的合成，并只发出一次 `TTS_END`
- 页面上已经显示的面试官文字保留
- `TurnProcessor`、`ClassificationPolicy` 的澄清、追问、切槽规则
- `interview.answer.silence-ms` 的配置键和默认 5000
- B1 / B2 的识别与合成实现，包括 `Speech_SegmentationSilenceTimeoutMs`
- 收尾句、报告状态、评分材料的范围

## 验收

1. 念题时开口：这一句立刻停，下一题的文字和音频都不出现，槽号不变。说完并静音满 `silenceMs` 后，只分类一次。
2. 答到一半短暂停顿再继续：两段转写合成一条，仍是这一题，中间不插入下一题。
3. 打断开场：先听完这轮，再念第一题。这轮话不进转写表，也不进评分。
4. 正常播完再答、澄清、追问、最后一题后收尾：仍按现在的分类结果开口。
5. 收尾被打断：报告流程仍能走完。
