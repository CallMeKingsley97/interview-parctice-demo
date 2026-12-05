# 出题与分类超时后的收口

日期：2026-12-05。依据 B2 自测 `ses_mxabgw3d`、`ses_mxabs460`、`ses_mxabvj8d`。

测试客户端的 SOCKS 代理、心跳和系统语音不改面试代码。智谱在面试官说出下一题之后的 `transcription.failed` 这次没有走到，不在本次修改里。

## 1. 出题

`PlanGenerationService` 共 4 次（`max-retries: 3` 加第一次）。循环里没有等待。`ses_mxabvj8d` 四次 `HTTP 503` 落在同一秒，然后整场 `FAILED`。504 则每次干等满 30 秒。10 道题的 `glm-4.6v` 慢的时候会超过 30 秒。

做法：

- 失败后下一次再试之前等待 1 秒、2 秒、4 秒。基数 `interview.plan.retry-backoff-ms`，默认 1000。单测把基数设为 0。
- 计划超时 30 秒改为 45 秒。后端 `interview.plan.timeout-ms` 改为 47000，比 Agent 多 2 秒。

## 2. 分类

分类、澄清、追问走对话超时 10.5 秒，后端读超时 12 秒，最多两次。两次都是 504 时，`TurnProcessor` 只发非致命错误，编排器把状态设回 `LISTENING`，没有下一句。

做法：

- 对话超时改为 20 秒。后端 `dialogue-read-timeout-ms` 改为 22000。澄清和追问共用这个预算。
- 分类两次都失败时，不推进槽位。念固定句 `Please say that once more.`，中文参考 `请再说一遍。` 播完后重新听。
- 澄清或追问失败仍只回到听，不念这句。

## 3. 已交卷原文不要再拼进下一句

交卷时 `takeAnswer()` 会把原文放进 `sealedSegments` 并清空缓冲。`overlapsSealed` 只丢掉几乎相同的重复。下一句如果是「上一句原文 + 新词」，占比不够，整段会留下。`ses_mxabvj8d` 的第二段字幕就是这样接在第一句后面的。

做法：新转写以前一段已交卷原文开头时，只保留多出来的词。没有多出来的词就丢掉。
