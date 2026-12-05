# 本地语音：不走 Azure，并保留切回远端的路径

> 日期：2026-12-05
> 范围：`interview-parctice-demo`。不改 `vcc/`，不改数据库代码。
> Azure Speech、Azure Realtime 朗读、B2 失败后降级到 B1，这些代码都留着。本地没有 Speech 凭据时不调用它们。凭据和 `SPEECH_DEFAULT_MODE` 补回去之后，远端行为与改前一致。

## 保留不动

| 内容 | 说明 |
|---|---|
| B1 `PipelineSpeechChannel`、`AzureSpeechSdkFactory` | 有 key 和 region 时仍走 Azure Speech |
| B2 的 Azure `speak()` | 仍把句子放进 `response.instructions` |
| `degradeToB1` | 有 Speech 凭据时，B2 失败仍降级到 B1，并重播当前句 |
| 数据库 | 只由根 `.env` 的 `DB_URL` 决定。切回远端改环境变量，不改 `application.yml` 的默认地址 |
| Agent 的 Azure 分支 | `provider=azure` 时仍走 `api-key`。本次不改 |

切回远端时，按 `issues/local-debug-connections-2026-12-05.md` 第 0.2 节改两个 `.env`，并补上 `AZURE_SPEECH_KEY`、`AZURE_SPEECH_REGION`。删掉 `SPEECH_DEFAULT_MODE` 后，默认模式回到 B1。

## 1. 页面默认模式跟随后端

`SPEECH_DEFAULT_MODE` 以前只在创建请求不带 `speechMode` 时生效。设置页把初始值写死成 B1，所以本地配了 B2 仍会提交 B1。

- `GET /api/v1/interview/speech-options` 返回 `defaultMode` 和 `b1Available`。
- 页面加载后用 `defaultMode` 设置单选。用户已经点过选项时，不再覆盖。
- Azure Speech 的 key 或 region 为空，并且 B2 开着时：`b1Available` 为 false，B1 单选不可用；解析结果里即使用户提交了 B1，生效模式也是 B2，原因 `server_default`。不用 `fallback`，那个原因在页面上表示“已改走 B1”。
- key 和 region 都有时，选 B1 仍是 B1，原因 `requested`。B2 关掉时，也不能改成 B2。

## 2. 智谱念稿走 glm-tts

主机名是 `bigmodel.cn` 时，`speak()` 不再发 `conversation.item.create` + `response.create`。那条路径 `response.done` 时没有音频。

改为 `POST {同一主机}/api/paas/v4/audio/speech`：

| 字段 | 值 |
|---|---|
| `model` | `glm-tts` |
| `voice` | `tongtong` |
| `response_format` | `pcm` |
| `stream` | `false` |

认证用 Realtime 同一把 key 的 `Authorization: Bearer`。非流式 PCM 是 24000 Hz、16 bit、单声道，再重采样成播放器要的 16000 Hz，按现有 `TTS_BEGIN` / `CHUNK` / `END` 送出。单次输入最长 1024 字，更长的句子按句号或空格切开再拼接音频。

听候选人仍走 Realtime 的 `input_audio_buffer.append`。`greeting_config` 保持关闭。Azure 的 `response.instructions` 分支不改。

glm-tts 失败且本机有 Azure Speech 凭据时，仍 `degradeToB1` 重播。没有凭据时只上报这次合成失败，不打开 Azure SDK，会话保持 `IN_PROGRESS`。

## 3. 没有 Speech 凭据时不降级到 B1

两处都会打开 B1：

- 建连失败时，`SpeechChannelFactory` 直接改开 B1。没有凭据时改为抛出原来的 B2 错误，不再调用 Azure Speech。开始流程仍会把会话标成 `FAILED`。
- 面试进行中 `degradeToB1`。没有凭据时关闭这条 Realtime 连接，把原来的 B2 原因作为非致命错误报出，不调用 `sessionService.fail()`，会话留在 `IN_PROGRESS`。之后的念稿仍走 glm-tts。有凭据时降级逻辑不变。

## 4. `FAILED` 可以结束

语音通道在开始时打不开，会把已经进入 `IN_PROGRESS` 的会话改成 `FAILED`。结束接口原先只接受 `IN_PROGRESS`，所以按钮得到 `Session is not active`。

`FAILED` 现在可以结束：状态改为 `ENDING`，报告状态改为 `GENERATING`，并发布原来的结束事件。`ENDING` / `COMPLETED` 仍幂等返回。还没开始的 `CREATED` 继续拒绝。

## 测试里的占位凭据

`application-test.yml` 写了占位的 `AZURE_SPEECH_KEY` / `AZURE_SPEECH_REGION`，并固定 `default-mode: B1`。这样已有的 B1 接口测试不随本机 `SPEECH_DEFAULT_MODE=B2` 改变。没有凭据时改走 B2，由 `SpeechModeResolverTest` 覆盖。
