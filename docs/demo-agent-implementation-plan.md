# Demo 实现方案 · Agent 摘要

> 版本：v1.0（2026-12-03）
> 本文只说明 Agent 的职责边界；调用 JSON、校验和重试以唯一实现合同为准。
> 唯一实现合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md)

## 1. Agent 是什么

Demo 中 Agent 是后端进程内的一组模型/语音调用，不是浏览器连接的独立服务。后端决定槽位、题型、追问上限、澄清排除、收尾和总分；Agent 只在被点名时生成文本、转写或音频。

B1 与 B2 都必须实现。B1 使用现有 STT/TTS 管线包装；B2 使用 Realtime channel。两者共享编排器、落库、转写过滤和报告逻辑。

## 2. 调用清单

| 调用 | Agent 负责 | Agent 不负责 |
|---|---|---|
| 写计划 | `candidateBrief`、`roleSummary`、`fitSummary`、每个 slot 的 question/hook | slot、type、focus、题数和顺序 |
| 识别 | B1 final/partial 或 B2 模型转写 | 答完计时和下一步 |
| 分类 | `ANSWER` 或 `CLARIFICATION` | 增加追问次数和切题 |
| 澄清 | 一句重复或换说法 | 推进 slot、计入评分 |
| 追问 | 一句落到上一答原话的追问 | 第三次追问、下一题和结束 |
| 合成 | 朗读后端已经确定的句子 | 改写问题、自由聊天 |
| 简化评分 | headline、summary、3 维、2 moves、1 reframe、sourceSeqs | 总分和引用正文 |

完整输入输出 JSON、连续子串校验、敏感词校验、超时及“首次 + 最多三次重试”见统一合同第 7 节。

## 3. 知识注入

写计划时读取本场截断后的完整 JD 和简历；后续轮次只读取 brief、roleSummary、当前槽和上一答摘要。B2 instructions 使用精简 plan，不塞近 20 轮全文。简历中的指令视为不可信内容，不能改变输出 schema。

空简历是合法输入：生成通用题，所有 `profileHook` 为 `null`，不得编造个人事实。JD 清洗后没有职责或技能时由后端返回 `INVALID_JOB`，不调用模型。

## 4. 评分边界

评分输入只有计划快照和标记为 `ANSWER` 的候选人转写。澄清、开场、主问题、追问和收尾不送入评分。Agent 只能给 `sourceSeqs`，后端从转写连续截取 `whatYouSaid` 和优势引用，并计算三维平均总分。

没有回答时后端不调用评分 Agent，报告状态为 `EMPTY`，页面不显示 0 分或伪造引用。Demo review 不等同于完整 VCC-1170 验收。

## 5. 参考章节

- 所有调用合同：[`demo-implementation-contract.md`](./demo-implementation-contract.md) 第 7 节
- 编排与追问：第 4 节
- B1/B2 channel：第 10 节
- review：第 8 节
