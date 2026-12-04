# 播完再听，没说话不切题

> 日期：2026-12-04
> 范围：语音播完确认、会话编排、回答缓冲、页面播放器
> 结论：音频块发完不等于这句话已经说完。下一句要等页面把这一句播完。播报期间的转写丢掉。没有候选人自己的话，不分类、不切槽。切槽只执行分类模型对这段话给出的 `NEXT`。

候选人没说「跳过」，有时根本没开口，上一句刚出声，下一句就接上，上一句被停掉。代码里有两条路，都不看候选人有没有要求换题。

## 现在为什么会切

合成器把一整句切成音频块推完，立刻 `TTS_END`。`PipelineSpeechChannel` 和 B2 的 `flushAudio` 都是循环发完块就 `emitEnd`。页面里的声音往往才刚开始播。

`applyTtsEnd` 在 `cancelled == false` 时马上执行这句登记的后续动作。开场登记的是 `askCurrentQuestion`。主问题、追问、澄清登记的是 `finishAiTurn`，状态改成正在听。两条都不看麦克风，也不调用分类。

页面收到下一句的 `TTS_BEGIN` 时，`PlayerQueue.beginTurn` 先 `stop()` 还在排程的音频。上一句因此被掐掉。

`commitAnswer` 拿到空白文本会返回，空回答本身不切槽。没说话却听到下一句，走的是「数据发完就执行下一步」，不是交卷。

题目还在播时，`acceptTranscript` 在 `PROMPTING` 和 `COLLECTING` 都会把转写收进缓冲。喇叭里的题干也会进去。静音满 `silenceMs` 就交卷。分类模型的 `NEXT` 表示「不必再追问」：答完了、没有缺口、追问满 2 次，都会是 `NEXT`。候选人明确说「下一题」只是其中一种。`ClassificationPolicy` 只要不是 `FOLLOW`，或者 `quote` 对不上，就 `COMPLETE_SLOT`，Java 念下一题。

B1 在 `SPEAKING` 下连续约 300 毫秒声音就发 `BARGE_IN` 并停播。这 300 毫秒可以是题目自己的声音。打断不直接切槽，停掉之后缓冲里的那一段仍会交卷。

## 改法

下一句只在两件事都成立之后开口：这一句已经在页面上播完，并且分类模型对候选人自己的话返回了 `ANSWER` + `NEXT`。

### 播完才执行下一步

`TTS_END` 且 `cancelled == false` 时，不再 `runAfter(pending)`。把这个动作按 `turnId` 挂起。

页面在两件都到齐后发一次客户端帧：

```json
{ "type": "PLAYBACK_DONE", "clientSeq": 3, "payload": { "turnId": "turn_07" } }
```

两件是：这一轮已经收到未取消的 `TTS_END`，并且 `AudioContext` 里排上的音频块都已播完（`sources` 空，并且当前时间已经过这一轮的 `playTime`）。同一 `turnId` 只发一次。后端重复帧直接忽略。`ClientPayload` 已有 `turnId`，不新增字段。

挂起动作按原句的角色执行：

| 这一句 | `PLAYBACK_DONE` 之后 |
|---|---|
| 开场 | 丢掉播报期间收进缓冲的转写，再 `askCurrentQuestion` |
| 主问题、追问、澄清 | 丢掉播报期间的转写，再 `finishAiTurn`，开始听这一题 |
| 收尾 | 再 `finalizeClosing`，避免收尾句被下一流程掐掉 |

不设「数据发完一段时间就当作播完」的后端超时。那种超时会回到现在的误切。音频上下文被浏览器挂起时，恢复播放后由页面补发 `PLAYBACK_DONE`。连接已经断开则不补念下一句。

### 播报期间的声音不进回答

`PROMPTING` 且这一句的 `PLAYBACK_DONE` 还没到时，`acceptTranscript` 直接返回，不写入回答缓冲，不刷新静音计时。

`PLAYBACK_DONE` 进入 `COLLECTING` 之前再清一次缓冲。开始听的时候缓冲是空的。

缓冲为空时，`commitAnswer` 保持现在的返回：不调用分类，不切槽，槽号和题目原文不变。收尾窗口已经打开时的空回答收尾逻辑不改。

### 切槽仍只执行模型的 `NEXT`

只有播完之后、候选人自己说出并交卷的那一段才送给分类。模型返回 `ANSWER` + `NEXT` 时，Java 才 `COMPLETE_SLOT` 并念下一题。候选人说「下一题」或「跳过」，仍由 `classify.md` 里已有的那句认成这个结果。Java 不用「音频发完」或「静音」代替这个判断。

追问要有缺口和原话、澄清不占槽、追问满 2 次不再追问，这些不改。它们的输入必须是上面这条候选人自己的话。

### 打断

`BARGE_IN` 和 B2 的 `speech_started` 仍只取消当前这句的声音。`cancelled == true` 时不执行会念下一句的挂起动作。开场被打断时，「念第一题」仍放进现有的推迟动作，等这轮话说完再念。主问题、追问、澄清被打断后只听，不切槽。

打断生效时丢掉打断前已经收进缓冲的转写。打断之后新来的转写才算候选人的话。喇叭回声触发的误打断会停掉这一句的声音，但不会换题。

收尾被打断时，收尾动作仍执行，避免面试关不掉。

## 改动落点

| 层 | 文件 | 改什么 |
|---|---|---|
| 播放 | `frontend/src/audio/player.ts` | 记住这一轮的 `TTS_END` 已到且未取消。最后一块播完时通知一次 |
| 页面 | `frontend/src/state/session.tsx` | 收到未取消的 `TTS_END` 后，等播放器播完再发 `PLAYBACK_DONE` |
| 事件 | `EventWebSocketHandler` | 识别 `PLAYBACK_DONE`，把 `turnId` 交给编排器。重复帧忽略 |
| 编排 | `ConversationOrchestrator.applyTtsEnd` | 未取消时只挂起后续动作。`PLAYBACK_DONE` 对上 `turnId` 才执行 |
| 运行时 | `SessionRuntime` | 按 `turnId` 保存挂起动作。提供播报期间丢弃缓冲 |
| 转写 | `acceptTranscript` | `PLAYBACK_DONE` 之前不收转写 |
| 测试 | 编排器侧 | 开场 `TTS_END` 后不念第 1 题；`PLAYBACK_DONE` 之后才念。播报期间的转写不进分类。空缓冲不切槽。候选人的话被模型判成 `NEXT` 后才切槽。打断不切槽。重复 `PLAYBACK_DONE` 只执行一次 |
| 测试 | 前端播放器 | 未取消的 `TTS_END` 到来且音频排空后才发出播完。取消的 `TTS_END` 不发播完 |

## 明确不动

- `ClassificationPolicy` 的追问、澄清、满 2 次和 `quote` 规则
- `classify.md` 里「明确要求下一题 → `ANSWER` + `NEXT`」
- `SlotPlanner`、题型提示、专业题角度
- 空白回答不切槽，以及收尾窗口里的空回答收尾
- 评分、口播文本、字幕中文参考

## 验收

1. 开场刚开始播：第 1 题的文字和音频都不出现。开场在页面上播完之后，才念第 1 题。开场不会被第 1 题掐掉。
2. 主问题正在播，候选人不出声：这题播完后进入正在听。不调用分类，不出现下一题。槽号不变。
3. 主问题正在播，麦克风里只有这句题干：题干不进回答缓冲。播完后缓冲是空的，仍停在这一题。
4. 候选人说完这一题，模型返回 `ANSWER` + `NEXT`：当前槽结束，下一题在上一句已经播完之后才开口。
5. 候选人说「下一题」或「跳过」：仍由分类模型认成 `ANSWER` + `NEXT`，然后才切槽。
6. 念题时打断：这一句的声音停止，下一题不出现。打断前收进缓冲的转写被丢掉。打断之后说的话静音到期后只分类一次。
7. 同一个 `turnId` 的 `PLAYBACK_DONE` 到两次：后续动作只执行一次。
