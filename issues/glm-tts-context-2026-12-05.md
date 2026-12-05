# 智谱念稿后把原句写回 Realtime 会话

> 日期：2026-12-05
> 范围：`interview-parctice-demo` 的 B2 智谱分支。Azure 的 `speak()`、B1、编排器和 Agent 不改。

## 问题

主机名是 `bigmodel.cn` 时，`RealtimeSpeechChannel.speak()` 用 `glm-tts` 合成 PCM，经 `TTS_BEGIN` / `CHUNK` / `END` 推给页面。这条路径不发 `conversation.item.create`，也不发 `response.create`。

声音能播。Realtime 会话里没有这句助手文本。模型听得见麦克风，上下文里没有刚问的题目。`ses_mxa634azu1K4WcPfrcz7` 上，模型自己的 `response.text.done` 和 `response.audio_transcript.done` 被忽略；候选人转写事件一次都没有。16:49:06 的 `call.hangup` 再走 B1 降级，本机没有 Azure Speech 凭据，听写 WebSocket 被关掉，只剩 `glm-tts` 还能念。

先前拿掉 `conversation.item.create`，是因为智谱上 `response.create` 念稿的 `response.done` 没有音频。出声和写入会话被一起删了。Azure 分支仍把句子放进 `response.instructions`，不受这次影响。

## 做法

出声和写入会话分开，这是 LiveKit `session.say(text, audio=...)` 和 OpenAI Realtime 的同一套做法。

| 动作 | 谁做 | 会不会让模型开口 |
|---|---|---|
| 播放 | `glm-tts` 的 PCM | 不会 |
| 写入上下文 | `conversation.item.create`，助手文本 | 不会。智谱和 OpenAI 都是只注入，不推理 |
| 让模型生成 | `response.create` | 会。这次不发 |

LiveKit 默认 `add_to_chat_ctx=True`：音频负责播放，文字进入之后那一轮的聊天上下文。只传音频时，上下文是空的。OpenAI 用 `conversation.item.create` 写历史，助手内容类型是 `output_text`，并且不能往历史里塞助手音频。`turn_detection.create_response=false` 保留 VAD，由客户端决定何时 `response.create`。

智谱的内容类型是 `text`，不是 `output_text`。`response.audio_transcript` 是另一路转写，文档写明不进入 Realtime 模型，不能拿它当写回正文。

固定题目写整句原文。被打断后只保留已播出片段是 LiveKit 的另一条规则，这次不做。

## 1. 念稿时写入助手文本

只在 `client.usesGlm()` 且还没有降到 B1 时做。`speak()` 排上 `glm-tts` 之前，WebSocket 仍开着就发送：

```json
{
  "type": "conversation.item.create",
  "item": {
    "object": "realtime.item",
    "type": "message",
    "role": "assistant",
    "status": "completed",
    "content": [{ "type": "text", "text": "后端定稿原句" }]
  }
}
```

- `text` 用 `speak()` 收到的原句。空白句子现在就会返回，不发送。
- 不跟 `response.create`。不把句子改写成 Azure 那条 `response.instructions`。
- 同一 `turnId` 的一次 `speak()` 只写一条。取消标记在发送前已经置上时不写。
- WebSocket 没开，或这次发送失败：打警告，继续 `glm-tts`。不因此 `degradeToB1`。
- 已降到 B1 时仍只调用 B1 的 `speak()`，不往已经放弃的 Realtime 连接写。

## 2. 智谱自己的音频不进入这一轮播放

`create_response` 已经是 `false`，这场日志里仍出现了 `response.audio.delta`。`flushAudio()` 会把这些字节当成当前 `turnId` 的又一次 `TTS_BEGIN` / `END`。

智谱分支忽略 `response.audio.delta`、`response.audio.done` 以及旧事件名，不写入 `audioBuffer`。随后的 `response.done` 在智谱分支不调用 `flushAudio()`。`glm-tts` 仍是这一轮唯一的播放源。

`response.created` 仍用来标记有无进行中的响应，供 `cancelTurn()` 使用。`conversation.item.input_audio_transcription.completed` 仍是候选人转写的唯一入口。听写事件这次不改；写回之后若仍没有该事件，下一题不会开始，那是另一项改动。

## 3. 对端挂断不拆掉听写

`call.hangup`、WebSocket `onClose`、`onError` 在智谱且没有 Azure Speech 凭据时，不再调用现在的 `skipAzureFallback()`。那条会关掉连接，并向编排器报 `SPEECH_CHANNEL_UNAVAILABLE`。

改为重连一次同一条 Realtime：

1. 关掉当前套接字，保留已念过的助手原句，按 `speak()` 顺序。
2. 重新连接并再发现在的 `sendGlmSessionUpdate()`。`greeting_config` 仍关闭，`create_response` 仍为 `false`。
3. 把保留的原句按顺序再各写一条 `conversation.item.create`。
4. 重连成功后继续接收麦克风音频。正在播放的 `glm-tts` 不重来。
5. 这一次重连失败，再报现在的非致命错误。不打开 Azure SDK，会话留在 `IN_PROGRESS`。不自动第二次重连。

有 Azure Speech 凭据时，现有的 `degradeToB1` 不变，包括失败后重播当前句。

## 不改

| 内容 | 原因 |
|---|---|
| Azure `speak()` 的 `response.instructions` | 那条模型回复自己会进入会话 |
| `glm-tts` 的地址、音色、PCM 重采样和分片 | 出声路径已经可用 |
| 打断后改写部分句子 | 这次写整句 |
| 候选人转写事件和 Agent 判定 | 写回不产生转写 |
| 前端播放器 | 仍只播 `TTS_*` |

## 测试

用假的 WebSocket 发送记录和假的 `glm-tts`，不访问智谱。

- 智谱 `speak("Please introduce yourself.")` 先发出上面的 `conversation.item.create`，正文等于该句，且没有任何 `response.create`。合成任务仍被提交。
- 发送抛错时不降级，合成任务仍提交。
- 空白句子不发送，也不合成。
- 智谱的 `response.audio.delta` 后接 `response.done`，监听器收不到新的 `onTtsBegin`。
- Azure 分支仍只发 `response.create`，不发 `conversation.item.create`。
- 没有 Speech 凭据时，对端关闭后重连成功会再发 `session.update`，并按原顺序重写已发送的助手句子，且不调用 B1。重连失败只报一次非致命错误。
