# B2 语音节奏与 B1 拆开

> 日期：2026-12-05
> 范围：`interview-parctice-demo` 的 B2 听写判停和出声。B1 的 Azure Speech 分段、追问次数、引用校验、按槽换题不改。不改表结构。
> 承接：`issues/glm-realtime-turn-2026-12-05.md` 把智谱的 500 毫秒提交和面试的 5 秒判答拆成两段，但 B2 会话里的 `silence_duration_ms` 仍写 5000。本文把这 5 秒从 B2 的听和播上拿掉。

## 做到以后

B1 仍用 5 秒把一次长回答收成一条，再分类。B2 停顿约 0.8 秒就结束这一小段：转写一回来就上屏，紧挨着的几段用 0.4 秒合成一答，分类一返回就开始念。下一题的题干已经在计划里，不用再等第二次生成。澄清和追问仍要等一次写稿。

念哪一句仍由 Java 决定。`create_response` 保持关闭，语音模型不自己选题。

候选人中途短暂停顿时，B2 会比现在更早接话。这是这次要换来的节奏。

## 不改

| 内容 | 原因 |
|---|---|
| 表结构、`interview_session.silence_ms`、`config_snapshot` | 运行时不读 `silence_ms`。这一列继续记下 B1 的 5000，新计时不入库 |
| `ClassificationPolicy` | 每槽最多 2 次追问、引用必须是原文连续子串、缺口规则，B1 和 B2 共用 |
| B1 `PipelineSpeechChannel` 与 `Speech_SegmentationSilenceTimeoutMs` | 继续用 `interview.answer.silence-ms` |
| Agent 的分类、澄清、追问提示词 | 只改这些调用何时开始，不改它们返回什么 |
| `vcc/` | 不在本次范围 |
| 智谱逐字字幕 | 这条连接只有 `transcription.completed`，没有 delta。字仍然是一句一出 |
| 前端 B2 的本地能量打断 | 合同禁止 B2 用本地 VAD。打断仍由服务端 `speech_started` 停掉正在播的声音 |

## 现状

`interview.answer.silence-ms`（5000）现在同时做三件事：

| 位置 | 作用 |
|---|---|
| `AzureSpeechSdkFactory.createSpeechConfig` | B1 识别分段 |
| `RealtimeSpeechChannel` 的 Azure 与智谱 `turn_detection.silence_duration_ms` | B2 判停 |
| `ConversationOrchestrator.scheduleCommit` | B1、B2 的定稿都再空等 5 秒才分类 |

智谱另外有本地 `COMMIT_SILENCE_MS = 500`。这场 `ses_mxa9skezPrYxn2SvlsNn` 里，最后一句转写在 18:30:29.309 到达，定稿在 18:30:34.346，正好多等了 5 秒。分类大约再花 1.1 秒。`glm-tts` 的 `stream` 为 false，整句合成完才 `onTtsBegin`。Azure 分支把 `response.output_audio.delta` 攒到 `response.done`，再从 24 kHz 重采样成 16 kHz 整段送出。

页面文案 `ruleB2` 已经写成「短暂停顿表示答完」。后端还没有按这句话做。

## 1. 两个新计时，只放配置

在 `interview.speech` 增加两项，默认值：

| 键 | 默认 | 用途 |
|---|---|---|
| `b2-endpoint-ms` | 800 | B2 通道认定「这一小段说完」 |
| `b2-merge-ms` | 400 | B2 上一条最终转写之后，再等多久没有新转写就把整答交给分类 |

`interview.answer.silence-ms` 保持 5000，只给 B1 分段和 B1 的 `scheduleCommit`。

`InterviewProperties.Speech` 增加这两个字段。所有 `new InterviewProperties.Speech(...)` 的测试构造一起补上。不写入 `config_snapshot`，也不新增数据库列。

通道上的 800 毫秒和编排器上的 400 毫秒只各留一道。B2 不再在 VAD 等 5 秒之后，编排器再等 5 秒。

## 2. B2 通道用短判停

`sendSessionUpdate()`（Azure）和 `sendGlmSessionUpdate()`（智谱）的 `silence_duration_ms` 改为 `b2-endpoint-ms`。`create_response` 仍是 false。

智谱服务端不会自己提交缓冲区。`COMMIT_SILENCE_MS` 改为读 `b2-endpoint-ms`，不再用单独的 500 常量。`speech_started` 之后连续静音达到这个值，发一次 `input_audio_buffer.commit`。没有 `speech_started` 不提交。提交成功后要等下一次开口。

智谱的 `interrupt_response` 保持 false。本地没有正在播放的 response，开口去取消会得到 `no running task found`。`speech_started` 继续只停本地朗读。

Azure 上有正在播放的 `response`。`speech_started` 已经会进 `onBargeIn` → `cancelTurn`，并在 `responseActive` 时发 `response.cancel`。这条保持。不要把前端 B1 的能量打断打开给 B2。

## 3. 编排器按模式分叉

`scheduleCommit` 按当前生效模式选延迟：

- B1：`answer.silence-ms`（5000），与现在相同。
- B2：`b2-merge-ms`（400）。

临时帧和最终转写都重置这个窗口，和现在一样。窗口只决定何时 `processFinal`。B2 的字幕继续在转写到达时用 `previewAnswer()` 发 `final=false`，不等这个窗口，也不等分类。

B2 降级到 B1 之后，生效模式已是 B1，后续提交走 5000。降级当次不重算已经武装的那一次延迟。

分类、澄清、追问、下一题的原文、追问上限都不改。`COMPLETE_SLOT` 的下一题题干来自已有计划，分类返回后直接 `speak()`。澄清和追问仍先向 Agent 要一句新稿，再 `speak()`。

## 4. 稿子按块出声

Java 仍然把定稿整句交给 `speak()`。通道负责第一声不必等整句合成完。

智谱 `GlmTtsClient`：`stream` 改为 true。按智谱 `glm-tts` 的流式响应读 PCM，第一块到达就 `onTtsBegin`，之后每块 `onTtsChunk`，结束再 `onTtsEnd`。取消旗标在每一块之前检查。合成失败仍只 `reportGlmFailure`，会话留在 `IN_PROGRESS`，不降到 B1。非流式整句拼接保留为流式读失败时的退路，退路要打日志。

Azure：第一块 `response.output_audio.delta` 就 `onTtsBegin` 并送出重采样后的 16 kHz 块，`response.done` 再 `onTtsEnd`。重采样按块做，块与块之间留下边界样本，避免接缝爆音。`response.done` 不再把整段攒完才第一次出声。

播放器已经会把到达的 PCM 块排进 `AudioContext`。前端不用为了出声改协议。

## 5. 效果

以这次实测为对照。候选人停止说话之后：

| 环节 | 现在 | 拆开之后 |
|---|---|---|
| 智谱提交音频 | 本地 500 毫秒，会话 VAD 仍标 5000 | 本地 800 毫秒，会话 VAD 也是 800 |
| 字幕 | 提交后再加 0.4–2.2 秒转写 | 不变，转写一到就上屏 |
| 开始分类 | 最后一条转写后再等 5000 毫秒 | 再等 400 毫秒 |
| 下一题出声 | 分类约 1.1 秒，再加整句合成 | 分类之后第一块音频就播 |
| 澄清或追问 | 上面再加一次写稿和整句合成 | 写稿保留，出声改成第一块就播 |
| B1 | 5 秒分段，再等 5 秒分类 | 不变 |

B2 从「停下」到「开始分类」大约少 5 秒。听不到字逐个长出来。澄清和追问的那一次模型调用还在。

## 6. 测试

不访问智谱、Azure 或数据库。用现有的假 WebSocket 和假 TTS。

- B1 的 `scheduleCommit` 仍是 5000。B2 的最终转写在 400 毫秒量级触发 `processFinal`，在此之前字幕已经是 `final=false`。
- 智谱 `session.update` 的 `silence_duration_ms` 为 800，`interrupt_response` 仍为 false，不发 `response.create`。静音满 800 毫秒发一次 `input_audio_buffer.commit`。
- Azure `session.update` 的 `silence_duration_ms` 为 800，`create_response` 仍为 false。
- 假的流式 TTS 先吐一块、再吐一块：第一块之前就已经 `onTtsBegin`。取消发生在两块之间时，第二块不送出。
- `OrchestratorQuestionHoldTest` 里「定稿先上屏、静音到点才分类」的断言改成按模式读延迟。B1 用例不要改成 400 毫秒。

## 7. 上线注意

`application.yml` 和 `InterviewProperties` 改完要重启后端。已经写在库里的 `silence_ms = 5000` 不用刷。

## 8. 页面上的延迟读数

不改表，不加列，也不把读数写进 `config_snapshot` 或转写表。WebSocket 帧仍不入库。数字只活在这一场的浏览器里，离开面试页就丢掉。

右上角、倒计时下面一行。有读数才出现。

| 读数 | 起止 | 绿色 | 琥珀色 | 红色 |
|---|---|---|---|---|
| 字幕 | 本地判定说完，到 `USER_TRANSCRIPT` | ≤ 1.5 秒 | 1.5–2.5 秒 | > 2.5 秒 |
| 接话 | 同一次说完，到面试官文字（`AI_TEXT` 或 `QUESTION`） | ≤ 9 秒 | 9–12 秒 | > 12 秒 |

说完的判定与智谱本地提交对齐：音量持续低于静音阈值 500 毫秒，起点算这 500 毫秒的开头。面试官正在说话时不计，避免喇叭回声被当成候选人停说。新的一次开口清掉上一拍的计时，页面上保留上一拍字幕，用来对照颜色。

接话的 9 秒把当前 B2 仍在用的 5 秒判答算进正常范围。拆开第 3 节之后，正常接话会落到 2 秒上下，仍然是绿色。超过 12 秒才标红，用来抓住第二次写稿或合成卡住，而不是把设计内的等待整段标红。

这场已经测到的字幕耗时可以对照：提交后 0.4 秒转写约为 0.9 秒，提交后 2.2 秒转写约为 2.7 秒。后者应显示为红色。
