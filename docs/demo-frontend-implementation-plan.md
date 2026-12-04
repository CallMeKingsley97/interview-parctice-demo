# Demo 实现方案 · 前端

> 版本：v1.3（2026-12-03）
> 本文是 React 四屏的交互和浏览器行为。目录、端口、构建见 [`demo-architecture.md`](./demo-architecture.md)。
> 请求、帧、报告字段仍只以 [`demo-implementation-contract.md`](./demo-implementation-contract.md) 第 5、6、8、11 节为准。本文不新增路由，也不另写一套字段。

## 1. 页面是什么

一个 React 单页，四屏是界面状态，不是四条要深链的业务路由：

`SetupScreen` → `CheckScreen` → `InterviewScreen` → `ReviewScreen`

刷新后没有本场会话，就回到录入。合同不要求断线补拉，页面也不把 `sessionId` 恢复成一场进行中的面试。

模块边界沿架构文档：

| 目录 | 页面职责 |
|---|---|
| `screens/` | 四屏的结构和文案 |
| `api/` | HTTP。错误体用合同第 5.1 节 |
| `transport/` | 两条 WebSocket、ticket、`serverSeq` 去重 |
| `audio/` | 2 秒检查、PCM 采集、播放队列、B1 的本地 VAD |
| `state/` | 只按服务端事件归约。页面不自己推进槽位 |
| `features/setup` | 上传、回填、创建会话 |
| `features/camera` | 预览、全屏、到点截一张 |
| `features/review` | 按返回数组渲染，不补算 |
| `public/pcm-worklet.js` | 独立加载，不进 bundle |

界面语言是英文。设计参考是 `stuff/pic/` 四张图，取舍见第 9 节。浏览器只连接后端，不拼提示词，不保存模型地址或凭据。

## 2. 页面不决定的事

题数、槽位顺序、追问上限、澄清是否计分、总分、引用正文、B2 是否降级、下一题，都由后端决定。

- 题号用 `QUESTION.slotNo / totalSlots`。追问和澄清留在当前格。
- 倒计时用 `POST /start` 返回的 `startedAt + durationMs`。到 0 保持 `0:00`，不自动切题，不自动结束。
- `questionCount`、`durationMs` 不在页面写死。演示默认 15 分钟、初始 10 道主问题，续题后以服务端 `totalSlots` 为准。只用于没有服务端值时的说明，不用于开场之后的显示。
- `SPEECH_MODE` 的最后一帧覆盖创建响应里的意向模式。降级后徽标改成 `B1`，并写明已从 live voice 切到 standard voice。
- 没有 partial 也要显示 final。页面不得等临时字幕才往下走。

## 3. 录入

### 3.1 字段

| 控件 | 提交 | 约束 |
|---|---|---|
| Job title | `jobTitle` | 必填 |
| Company | `company` | 可空 |
| Job description | `jdText` | 必填。可粘贴，也可上传后回填再改 |
| Resume | `resumeText` | 可空。空简历合法，题目会更泛 |
| Question types | `questionTypes` | 至少一种 |
| 通讯方式 | `speechMode` | 只有 `B1`、`B2`。默认选中 `B1`。示例岗位不改这一项 |
| Camera | `cameraEnabled` | 默认关 |

`language` 固定提交 `en-US`。

简历正文放进 `POST /api/v1/interview/sessions`，与合同第 5.3 节一致。本 demo 没有职业档案编辑器，页面不调用档案接口，也不在创建之后改同一场的计划。

### 3.2 题型怎么提交

勾选框按这个顺序展示：Introductory、Behavioural、Technical。这是控件顺序，不是槽位顺序。

「页面不排序」指两件事：不决定哪一槽用哪种题，也不为了配合排槽去重排用户的选择。`questionTypes` 按用户点选的先后提交。槽位、题量和顺序只以后端为准。

三种题的说明：

- Introductory：短自我介绍，只占第一槽。
- Behavioural：一段过去的经历，本人做了什么，后来怎样。
- Technical：面对这个职位会怎么做。

### 3.3 通讯方式

`stuff/pic/select.png` 里的 Voice / Written 不实现。合同第 1.2 节排除 Written。录入上这一项叫通讯方式，两个选项就写成 `B1` 和 `B2`，随创建请求的 `speechMode` 提交。

- `B1`：浏览器在用户开口时打断面试官。
- `B2`：开口由服务端发现，浏览器不发本地打断。

默认 `B1`，对应 `interview.speech.default-mode = B1`。选择示例岗位时只替换职位、公司和简历，不把通讯方式改回 `B1`。检查屏在三条规则前写出本场是 `B1` 还是 `B2`。

### 3.4 摄像头同意

同意勾选只存在于页面上，创建请求里没有 `cameraConsent`。选 On 但未同意，不能提交。选 Off 时清掉同意，并提交 `cameraEnabled: false`。

说明文案要写明：视频流不上传；摄像头开着时，在第 5、10、15 分钟各送一张静帧。

### 3.5 上传

`POST /api/v1/interview/documents/parse`。成功则把 `text` 填回对应输入框，用户可以再改。`truncated = true` 时说明文件被截短。`parseStatus = FAILED` 或 HTTP 错误时，保留原有文本，展示服务端 `message`，用户改为粘贴。页面不解析 PDF 或 Word。

### 3.6 提交之后

创建接口立刻返回，`planStatus` 初始为 `GENERATING`。页面马上进入检查屏，不等计划正文。随后打开事件 WebSocket，并开始用 `GET /api/v1/interview/sessions/{sessionId}` 看计划状态。

## 4. 检查

### 4.1 三条规则

检查屏始终显示三条。第二条按本场所选模式只放下面两句中的一句。

1. The interviewer chooses what comes next. You cannot skip, repeat, or pause.
2. `B1`：A short pause ends your answer. Speaking over a question stops the voice, and the words stay on screen. `B2`：A short pause ends your answer. The interviewer stops talking when you start.
3. Questions come from the job description, and from the resume when you added one.

简历为空时，另外显示：No resume added. Questions will stay general.

### 4.2 麦克风

列出 `audioinput`。用户选定一台后，用这一台做 2 秒检查。检查流和正式面试流分开，检查结束释放检查流。

2 秒只证明这台设备在送声。页面提示用户说几个词。2 秒内收到音频帧，且音量超过静音阈值，记为通过。换设备后，通过状态作废，要重新检查。权限被拒绝或没有设备时，开始按钮保持不可用，并写明原因。

正式回答的静音计时在后端，默认 5000 毫秒。页面不用这 2 秒去判断用户说完了。

### 4.3 计划状态

只显示状态，不显示计划正文，不预览问句。

| 状态 | 页面 |
|---|---|
| `GENERATING` | Preparing questions. 开始按钮不可用 |
| `READY` | Questions are ready. 还要等麦克风通过 |
| `FAILED` | 显示服务端消息，否则用 Questions could not be prepared. 只提供 Retry |
| `INVALID_JOB` | 回到录入，表单保留，展示服务端消息 |

Retry 只调用 `POST /api/v1/interview/sessions/{sessionId}/plan/retry`，且只在 `FAILED` 时出现。`INVALID_JOB` 不提供 Retry。

状态来自事件帧 `PLAN_STATUS`。事件连接断开时，检查屏继续用 `GET` 会话看 `planStatus`。两种来源写进同一处状态，后到的覆盖先到的。

### 4.4 开始按钮

同时满足才可点：

- 已选中一台麦克风；
- 这台麦克风的 2 秒检查通过；
- `planStatus = READY`。

点击回调里先恢复 `AudioContext`，再 `POST /start`。恢复发生在这次点击里，不提前到检查阶段。

### 4.5 返回修改

开始之前的 Edit job、`INVALID_JOB` 回到录入，是同一种行为：

- 表单里的职位、公司、JD、简历、题型、语音模式、摄像头选择都留着；
- 丢掉当前 `sessionId`、两条连接和票据；
- 下次提交新建一场；
- 不调用计划重算，也不把 Retry 当成修改。

用户在检查屏改不了已经送出的 JD。要改，就回到录入再提交。

### 4.6 票据过期

票据有效期 5 分钟，一次性，合同没有续签接口。页面不发明续票请求。

检查屏在事件连接断开后，仍用 `GET` 看计划是否就绪。用户点击开始时，若音频票据已经被用掉或过期，连接失败，页面说明连接已过期，并按第 4.5 节回到录入新建一场。不带着旧会话进入面试。

## 5. 面试

### 5.1 屏上有什么

- 左上：职位；有公司则放在职位下面。用的是用户录入的文字，不是计划正文。
- 右上：模式徽标（`B1` 或 `B2`）、倒计时、`Question {slotNo} of {totalSlots}`、阶段。
- 中央：圆球，圆球下方是本场对话。
- 底部：麦克风状态、摄像头开关（本场 `cameraEnabled = true` 才出现）、End interview。
- 右下：摄像头小窗。本场没开摄像头则不显示。

深色文字是面试官，来自 `AI_TEXT`。浅色文字是候选人，来自 `USER_TRANSCRIPT`。本场已经出现的句子都留下，放在限高区域里，超出后只在这个区域里滚动。

面试官文字整句追加，不逐字长出来。候选人的临时帧只改最后一条；定稿后这条固定。下一条面试官文字到来时，不删已经留下的候选人文字。

视口已经贴着底部时，新内容追加后滚到底。用户已经往上翻、底部不在视口里时，不抢滚动，显示「回到底部」。点击后滚到最新一条，按钮隐藏。用户再滚回底部时，按钮也隐藏。

`QUESTION.text` 与口播是同一句。进度用 `QUESTION`，句子用 `AI_TEXT`。两处都写到了句子时，页面追加这一整句，不拼接、不改写。

### 5.2 阶段怎么写

| `kind` 或状态 | 题号 | 阶段文案 |
|---|---|---|
| `OPENING` | 不显示第几题 | Opening |
| `QUESTION`，且本槽没有追问 | `Question {slotNo} of {totalSlots}` | Introductory / Behavioural / Technical |
| `FOLLOW_UP`，或 `followUpCount > 0` | 题号不变 | `{类型} follow-up` |
| `CLARIFICATION` | 题号不变 | Clarifying this question |
| `CLOSING`，或 `AI_STATE = ENDING` | 不显示第几题 | Closing |

题型标签用 `questionType`，不由页面从题干推断。

### 5.3 圆球

| `AI_STATE` | 样子 |
|---|---|
| `SPEAKING` | 暖色圆球，波纹，缓慢旋转 |
| `LISTENING` | 同一圆球静止，外面一圈浅色环 |
| `THINKING` | 静止，饱和度明显降低，没有环 |
| `ENDING` | 暖色圆球静止，没有环 |

听和思考必须能分开，不能只靠一句状态文字。系统打开「减少动态」时，说的状态不再旋转，改成一圈更深的环，和听的浅环区分开。

### 5.4 没有暂停

不提供跳题、重复、暂停、静音。底部红色麦克风表示正在采集，不是开关。面试进行中持续上行 PCM。

浏览器收回麦克风权限时，页面说明麦克风已中断，不自行调用结束接口。事件连接按合同第 6.2 节继续发送 `PING`。现行合同没有「停麦后改发全 0 帧」这条协议，页面不发明它。

### 5.5 打断

只在 `speechMode = B1` 且 `AI_STATE = SPEAKING` 时做本地检测。连续约 300 毫秒人声，对当前 `turnId` 发送一次 `BARGE_IN`，带上 `lastPlayedAudioSeq`。同一回合重复检测到，不再发送。

打断只清空播放队列并静音。已经显示的 `AI_TEXT` 保留。`B2` 关闭本地 VAD，等服务端的 `speech_started`。中途收到降级帧变成 `B1` 之后，才允许本地打断。

### 5.6 播放

下行按 `turnId + seq` 排队，从 0 开始。新回合的 `TTS_BEGIN`、本回合 `TTS_END.cancelled = true`、或本地打断时，清空队列并停掉已排上的声音。迟到的、属于已取消回合的 chunk 丢掉。

正常的 `TTS_END` 表示没有更多 chunk，已经排上的声音放完，不在收到 `TTS_END` 的瞬间掐掉。

### 5.7 摄像头

`cameraEnabled = true` 时打开本地预览。预览给用户看时可以镜像。上传的静帧不镜像。小窗点击进入全屏，再点击或退出全屏回到小窗。视频流不上传。

截图时刻用合同第 3.2 节的默认值：第 5、10、15 分钟。`POST /start` 不下发这个列表，第 5.9 节也只接受这三个 `minuteMark`，所以页面使用这份默认值，而不是再写一套时长或题数。

从 `startedAt` 算分钟。到达某个时刻时摄像头仍开着、并且取得到画面，就上传一张 JPEG 或 PNG，然后不等分析结果。当时摄像头已关、或取不到画面，这个时刻跳过，不补拍，不上传黑图。同一个时刻失败最多再试两次，之后放弃，不挡住面试。用户在某个时刻之前关掉摄像头，这个时刻不再补。结束后不再上传。

### 5.8 结束

End interview 先确认。确认后调用 `POST /end`。请求失败则留在面试，结束按钮恢复，并展示错误。请求成功或服务端已经进入 `ENDING` 时，停止上行，结束按钮不可用。

收尾句仍在本屏播放和显示。报告到达 `READY`、`EMPTY` 或 `FAILED`，且收尾音频已经结束或本场没有收尾音频时，进入 review。收尾音频一直不结束时，报告到达终态 12 秒后仍进入 review。

最后一槽由服务端自动收尾时，页面同样停止上行并等待报告，不要求用户再点一次结束。

## 6. review

进入本屏后用 `GET /api/v1/interview/sessions/{sessionId}/report`。`GENERATING` 或 `NONE` 时显示 Preparing your feedback. 并继续轮询。轮询到终态即停止。

### 6.1 `READY`

只按数组的实际长度渲染。不补空维度，不自己算平均分。`overallScore` 不是数字，就不画分数环。

只渲染这三个维度：`answer_relevance`、`answer_structure`、`specific_examples`。服务端若多给了 Problem-solving 或 Communication，页面不画。每个维度用返回的 `label`、`score`、`reason`。条形长度是 `score / maxScore`，`maxScore` 缺省按 10。

`moves` 最多 2 条。`reframes` 最多 1 条。`workedWell` 最多 1 组。没有的块不占位。

- `sectionRollup` 单独成块，标题用 Across your answers。不逐条列出各槽小节。空则不画。
- `cameraSummary` 单独成块，标题用 On camera，放在总评附近，作为总评的附加段。不写进 `summary` 字符串，也不放进维度列表。空则不画。
- 改写块用 What you said / Say it like this。优势块用 What worked well，引用单独成句。

不画社区百分位，不画 Your progress，不画第三行动，不画额外改写。

### 6.2 空和失败

`EMPTY`：显示 This interview has no answers to review. 不显示 0 分、空维度或编造的引用。

`FAILED`：显示服务端可读错误，否则显示 Feedback could not be prepared. 合同没有报告重试路由，页面不提供 Retry。

两种终态以及一份已经看完的 `READY`，都可以 Practice another：丢掉本场会话，回到录入，表单保留。

## 7. 音频实现约束

- `AudioContext.resume()` 放在 Start interview 的点击回调里。
- `pcm-worklet.js` 读取 `AudioContext.sampleRate`，降到 PCM16、little-endian、16 kHz、单声道。每帧 40 毫秒、640 个样本、1280 字节。不把 48000 或 44100 写死，也不把设备原始采样率直接上行。
- 检查用的 `AudioContext` 和媒体流，在 2 秒结束时关闭。正式面试另开流。
- 采集节点不要接到扬声器。播放用单独的增益节点，打断时停掉已调度的 buffer。

## 8. 事件怎么进界面

事件连接按 `serverSeq` 去重，只处理更大的序号。页面消费这些类型：`SPEECH_MODE`、`PLAN_STATUS`、`AI_STATE`、`AI_TEXT`、`QUESTION`、`USER_TRANSCRIPT`、`TTS_BEGIN`、`TTS_END`、`REPORT_STATUS`、`ERROR`。`TURN_END` 不用来自行切题。

音频连接上的 `TTS_CHUNK` 进入播放队列。`TTS_BEGIN` / `TTS_END` 若出现在音频连接上，和事件连接用同一套处理，不能因此把同一回合重置两次播放。

`ERROR.fatal = true` 时展示 `message`，不猜测下一种模式或下一题。

## 9. 设计图取什么

| 图 | 沿用 | 不沿用 |
|---|---|---|
| `select.png` | 题型勾选、说明图标、摄像头卡片、On/Off、同意句 | Voice / Written。改成通讯方式 `B1` / `B2` |
| `interviewing.png` | 白底、左上职位和公司、右上倒计时、中央暖色圆球、深色问句、浅色回答、底部 End interview、右下小窗 | 把麦克风画成可暂停的开关；跳题、重复、暂停。图上只有当前一问一答；实现保留完整对话，限高滚动，离开底部时显示回到底部 |
| `result1.png` | 桃色总分卡、橙色分数环、Where you stand 的橙色条、有序号的行动 | Problem-solving、Communication、百分位、Your progress、写死「3 moves」 |
| `result2.png` | What you said / Say it like this、What worked well 的引用 | 把一条改写画成三张重复卡片 |

圆球是面试屏上唯一持续运动的元素。review 用总分卡和维度条区分层次，不把每块都做成同一种阴影卡片。

## 10. 联调顺序

能力按合同第 12 节推进，工程仍然是上面的 React 模块，而不是按阶段改一个脚本：

1. S1：PCM 上行、final 字幕、两条连接可关。
2. S2：文件回填、计划四态、Retry、`INVALID_JOB` 回录入、开始按钮双条件。
3. S3：播放、三态圆球、澄清和追问的显示、B1 打断。
4. S4：结束、收尾、review 三种终态、截图附加段。
5. S5：B2 关闭本地 VAD；降级帧改徽标。

字段名冲突时改本文去对齐合同，不在页面里兼容另一套名字。
