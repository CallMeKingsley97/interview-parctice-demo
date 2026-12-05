# 会话离开后要中止，并停掉后续出题

> 日期：2026-12-05
> 范围：`interview-parctice-demo` 后端。检查页刷新或离开后，原来的 `CREATED` 会话仍继续打模型。

## 问题

会话号只在页面内存里。刷新、关掉页面，或检查页离开，事件通道会以关闭码 1001 断开，轮询也会停。后端的 `onEventDisconnected` 只把运行时标成未连接。`ConnectionWatchdog` 只关掉空闲套接字，不改会话状态。`ABORTED` 在枚举里，没有任何写入。`end()` 只接受已经开始的 `IN_PROGRESS`，或语音失败后的 `FAILED`。

所以离开页面不会取消计划线程。正在飞的那一次模型调用停不掉，后面的重试仍会打满。

## 判定

用租约，不在套接字一断时立刻终止。检查页出题期间每 2 秒有一次 `GET /sessions/{id}`，事件通道连着时每 15 秒有一次 `PING`。这两样和事件通道重新连上都算「还在」，并取消已经排上的中止。

| 状态 | 宽限 | 什么时候开始计 |
|---|---|---|
| `CREATED` 且计划仍是 `GENERATING` | `interview.session.created-absent-ms`，5 秒 | 创建后尚未出现查询或连接；事件通道断开 |
| `CREATED` 且计划已是 `READY` / `FAILED` / `INVALID_JOB` | `interview.ws.event-idle-ms`，90 秒 | 事件通道断开 |
| `IN_PROGRESS` | 同上，90 秒，从最后一次 `PING` 或事件通道连上算 | 每次 `PING`、事件通道连上、调用开始；断开时按剩余时间重排 |

5 秒只覆盖还在出题的会话。计划一旦就绪，检查页会停止轮询，事件通道断了也不会自动重连。这时若仍用 5 秒，人还在检查页上也会被收掉。90 秒内可以点开始；人已经离开则释放名额。进行中的面试不把音频帧算进租约，关麦不能把会话收掉。`ENDING`、`COMPLETED` 不再计时。

正在飞的 HTTP 调用等它自己结束，最多再占一轮超时。循环在下一轮开始前看到 `ABORTED` 就返回，不再调用模型。

## 收场

宽限到了，并且这场仍然没有连接、也没有新的查询或心跳：

- `CREATED` → `ABORTED`。计划若还是 `GENERATING`，收成 `FAILED`，错误码 `SESSION_ABORTED`。已是 `READY` 的计划不改。
- `IN_PROGRESS` → `ABORTED`。关掉语音通道和两条套接字，清掉这场的运行时。不发 `SessionEndingEvent`，不出报告。

`applyPlan` 写回前再看会话。已经不是 `CREATED` 的，丢掉这次结果，不能写成 `READY`。重试接口在会话已是 `ABORTED` 时拒绝。`end()` 仍拒绝还没开始的 `CREATED`。`ABORTED` 不计入 `countActive`。

出席表放在内存里，不改表。单进程重启后，旧的 `CREATED` 不会自动补收。
