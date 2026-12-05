# 智谱 Realtime 自己提交这一轮

> 日期：2026-12-05
> 范围：`interview-parctice-demo` 里主机名为 `bigmodel.cn` 的 B2。Azure 主机上的 `gpt-realtime` 分支、B1 通道、Agent 的 `glm-4.6v`、`ConversationOrchestrator` 的判答和出题不改。
> 承接：`issues/glm-tts-context-2026-12-05.md` 已经把定稿写回会话，并停掉智谱自己的音频播放。本文前半的「不降到 B1」和「开口不发 `response.cancel`」已经在代码里。这次补上候选人音频的提交。

## 做到以后

候选人说完一句，中间面板出现这句原文，编排器用它进入下一题。题目仍由 `glm-tts` 念。挂断或合成失败只留在这条智谱连接上。

`azure.realtime` 继续读。智谱 WebSocket 和 `glm-tts` 的地址、密钥、`glm-realtime-flash` 就放在这里。`azure.speech` 的 key 和 region 不参与这条路径。

## 已经落地

只在 `client.usesGlm()` 时生效。Azure 主机的 B2 仍可降到 B1。

| 位置 | 行为 |
|---|---|
| `speakWithGlmTts` 合成失败 | 只 `reportGlmFailure`，会话留在 `IN_PROGRESS`，下一句仍走 `glm-tts` |
| `onPeerDrop`、智谱上的 `error` | 只重连这一条 Realtime，不调用 `sdkFactory.isConfigured()` |
| `SpeechChannelFactory.open` 建连失败 | 端点是 `bigmodel.cn` 时把原来的 B2 错误交回去，不调用 `openB1` |
| `speech_started` | 只停本地 `glm-tts`，不发 `response.cancel` |

挂断仍只自动重连一次：关掉当前套接字，再发 `sendGlmSessionUpdate()`，按原顺序重写已经发送的助手句子，不重念正在播放的 `glm-tts`。失败只报一次非致命 `SPEECH_CHANNEL_UNAVAILABLE`。

`response.audio.*` 不播放。`response.text.done` 和 `response.audio_transcript.done` 不写入用户字幕，也不驱动下一题。

## 问题

`ses_mxa7iyoszXRGCfU5GXgX` 在 17:26:26 之后多次收到 `input_audio_buffer.speech_started`。整场没有 `speech_stopped`、`input_audio_buffer.committed`，也没有 `conversation.item.input_audio_transcription.completed`。不再发 `response.cancel` 之后仍然如此。

同一套 `session.update` 直接连智谱、不经过编排器，重放「I have four years of experience building retrieval systems」并在后面加上静音，结果相同：只有 `speech_started`，模型接着说「喂，您还在吗？听得到我说话吗？」。打开 `create_response`、把听写设成 `whisper-1` 且 `enabled: true`、改成 WAV 分包、改成只带 `type: server_vad` 的官方会话，这一轮仍不结束。

把同一句 WAV 一次 `input_audio_buffer.append` 再 `input_audio_buffer.commit`，并打开听写之后，回来的是 `conversation.item.input_audio_transcription.completed`，`transcript` 为「i have four years of。」。音频听得清，缺的是把缓冲区收成用户消息。

当前 `sendGlmSessionUpdate()` 使用 `server_vad`，只追加音频，自己不发 `input_audio_buffer.commit`。会话回执里的听写是 `{"model":"standard","enabled":false}`。`ConversationOrchestrator.acceptTranscript` 只在最终转写到达、且阶段为 `COLLECTING` 时才接手，所以这次判答和下一题都没有执行。

## 1. 智谱上由我们提交这一轮

只在 `client.usesGlm()` 时生效。

`sendGlmSessionUpdate()` 增加 `input_audio_transcription: {"enabled": true}`。模型名沿用智谱自己的 `standard`。重连时的 `sendGlmSessionUpdate()` 带上同一字段。

`RealtimeSpeechChannel` 在 `speech_started` 之后，用已经上传的 PCM 判断静音。连续静音约 500 毫秒时发送一次 `input_audio_buffer.commit`。这次提交之前没有 `speech_started`，不提交。提交之后又出现 `speech_started`，才武装下一次。不发送 `response.create`。

这 500 毫秒只关闭智谱的音频缓冲区。面试原来的 `answer.silenceMs`（当前 5000 毫秒）仍由编排器在收到最终转写之后计算。

`handleEvent` 对这一轮的处理保持现有入口：

| 事件 | 处理 |
|---|---|
| `input_audio_buffer.speech_stopped` | 记下这一轮说话结束，不产生字幕 |
| `input_audio_buffer.committed` | 记下音频已提交，不产生字幕 |
| `conversation.item.input_audio_transcription.completed` | 非空 `transcript` 进入现有的 `onFinalTranscript` |
| `conversation.item.input_audio_transcription.failed` | 记警告，不把空文本当成回答 |
| `response.audio.delta` / `response.audio.done` | 继续不播放 |
| `response.text.done` / `response.audio_transcript.done` | 继续忽略，不写入用户字幕，不驱动下一题 |

已验证能听到这句话的那次重放，除了 `commit` 还发了 `response.create`。实施时不发 `response.create`。若只提交却没有转写，仍不把 `response.text` 当成候选人原话，先核对该会话回执里的 `input_audio_transcription.enabled` 是否为 true。

## 2. 编排业务保持原样

`ConversationOrchestrator`、`acceptTranscript`、`scheduleCommit`、`commitAnswer` 和 Agent 的 `glm-4.6v` 不改。通道交出去的仍是原来的最终转写 `onFinalTranscript(text, B2_REALTIME_MODEL)`。

| 规则 | 修复之后 |
|---|---|
| 只在 `COLLECTING` 收下转写 | 不变。念题期间的回声进不了判答 |
| 空文本、与已封口答案重叠的文本 | 仍丢掉 |
| 收到最终转写后再等 `answer.silenceMs` | 不变。缓冲区的 500 毫秒不代替这 5 秒 |
| 题目由 `glm-tts` 念，助手原文用 `conversation.item.create` 写回 | 不变 |
| Azure 主机的 `whisper-1`、`response.instructions`、`speak()` 的 `response.create` | 不变。失败仍可降到 B1 |

## 测试

用假的 WebSocket 和假的 `glm-tts`，不访问智谱，也不构造 Azure Speech SDK。

- 智谱 `session.update` 含 `input_audio_transcription.enabled = true`，且不发 `response.create`。
- `speech_started` 之后，PCM 静音约 500 毫秒，发出一次 `input_audio_buffer.commit`。没有 `speech_started` 时不发。
- 这次提交之后再次 `speech_started`，静音后才发下一次 `commit`。
- `input_audio_transcription.completed` 的 `transcript` 进入 `onFinalTranscript`。`speech_stopped`、`committed`、`response.audio_transcript.done`、`response.text.done` 不进入，也不产生新的 `onTtsBegin`。
- 端点为 `bigmodel.cn` 时，合成失败、`error`、`call.hangup` 都不调用 B1。`call.hangup` 仍只重连一次，并重写已发送的助手句子，不再次合成。
- `speech_started` 不发出 `response.cancel`。本地播放取消仍发生。
- Azure 主机的 `speak()` 仍只发 `response.create`，连接失败仍可降到 B1。
