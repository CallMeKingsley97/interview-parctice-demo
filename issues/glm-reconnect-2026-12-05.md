# 智谱语音按时长断开后继续重连

日期：2026-12-05。依据 B2 日志 `ses_mxai8nm8_G9Uvt00sT1P`、`ses_mxaj56hn0tS4wq9cA3Oz`。

不改数据库，不改前端状态。重连成功不发错误事件，页面上的「语音」保持已连接。Azure 主机仍走原来的降级，不套用这套次数。

## 1. 日志里发生了什么

智谱在 `session.created` 之后每 30 秒发一条 `heartbeat`。文档说明这是服务端自己报连接还活着，客户端不用回。

`ses_mxaj56hn0tS4wq9cA3Oz` 于 22:54:13 建连。心跳一直到 22:59:13，下一次心跳该到的 22:59:43 变成 `websocket closed:`，关闭原因是空的。距离 `session.created` 是 5 分 30 秒。后端重连成功，`restoredItems=5`。新连接再过 5 分 30 秒，23:05:13 又在心跳节拍上被关掉。代码当时只允许重连一次，于是 `GLM realtime stayed disconnected`，页面变成「语音已断开」。浏览器到后端的两条套接字这时还开着。

上一场 `ses_mxai8nm8_G9Uvt00sT1P` 是同一节奏：22:30:20 建连，22:36:20 被关，正好 6 分钟。重连后 22:37:15 智谱发了 `call.hangup`，同样因为不能再重连而停住。

## 2. 做法

改 `RealtimeSpeechChannel.onPeerDrop`。删掉「只重连一次」的 `reconnectAttempted`。

- 当前连接活过 30 秒（`STABLE_CONNECTION_MS`）后再断，就再连。重连时重新 `session.update`，并把已经写过的助手原句按原顺序再写一遍。正在播放的 glm-tts 不重来。本地提交状态清掉，等下一次开口。
- 活不满 30 秒就断，只再试 1 次（`MAX_RAPID_RECONNECTS`）。还是立刻断，报一次 `SPEECH_CHANNEL_UNAVAILABLE`，语音状态变红。
- 一场里按时长重连最多 8 次（`MAX_RECONNECTS`）。15 分钟大约会遇到 3 次，8 次覆盖更长的一场。用尽后同样只报一次。
- 重连过程中旧套接字的 `onClose` 不再当成新的挂断。`connect` 抛错时立刻报这一次，不再空转。

这三个数是通道里的常量，不进 `application.yml`。它们不随环境变化。日志用 SLF4J 占位符，带上 `attempt` 和原因。

## 3. 测试

`RealtimeSpeechChannelTest`，不访问智谱：

- 挂断一次仍重连，并原样再写已说过的两句。
- 把连接标成已活过 30 秒后，连续两次挂断会连到第 3 条套接字，不报错。
- 刚连上就连续挂断两次：只多连一次，然后报 `SPEECH_CHANNEL_UNAVAILABLE`。
- 稳定挂断 8 次都重连；第 9 次停住并报错。
- 重连时 `connect` 失败，只报一次。

Java 改动需要重启后端。上一场已经报过断开的面试不会自己恢复。
