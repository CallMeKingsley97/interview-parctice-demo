# 开场邀请、时长续题、答案隔离

> 日期：2026-12-04
> 范围：计划落库、开场白、`TurnProcessor` 收尾、`SessionRuntime` 回答缓冲、`ConversationOrchestrator` 转写入口
> 结论：勾了开场时，第 1 槽改说固定的自我介绍邀请。计划题问完时，收尾窗口还没开就再补一道，直到窗口打开或到达上限。交卷后，和刚交卷那几段重合的迟到定稿不再进入下一题。

三件事互不代替。开场槽的问句写错，加题数也补不回来。题数不够，只修转写隔离也还会提前结束。转写串题，问句和时长都对了，下一题的答案里仍会带上一题的话。

## 1. 开场先请对方自我介绍

界面把 `INTRODUCTORY` 写成「一段简短的自我介绍，只占第一题」。`SlotPlanner` 也把勾了开场的第 1 槽标成这个题型。口播没有走这条定义。

`buildOpeningText` 只说欢迎、岗位和题数，然后 `askCurrentQuestion` 念 `slot.question()`。这句是计划模型写的。第 1 槽交给模型的考察点是 “Career background and motivation”。计划提示要求问句贴简历，`profileHook` 还要从简历里原样抄。`PlanValidator` 只检查这句像不像问句。结果是开场一结束，第一句已经在问简历里的某段经历。候选人还没做过自我介绍。

只勾开场时，四槽的考察点都是同一句，后面几题也会继续挖简历。这次只改第 1 槽。第 2 槽及以后仍用模型写的职业背景题，但它们发生在自我介绍之后。

### 改法

计划仍由模型生成，校验规则不放宽。`PlanValidator.apply` 在组装槽视图时，若第 1 槽的题型是 `INTRODUCTORY`，把这一槽的 `question` 和 `questionZh` 换成固定邀请：

| 语言 | 文本 |
|---|---|
| 英文，口播和 `question` | Please introduce yourself. Tell me what you do now, one result you can explain, and why you want this role. |
| 中文，`questionZh` | 请做一段自我介绍。说说你现在做什么、一件你能讲清楚的结果，以及为什么想来这个岗位。 |

这两句放在一处常量里，落库和开场白都引用它，避免两处各写一遍。侧栏提纲仍是给候选人看的填空，面试官不念那份提纲，也不点名简历里的项目。第 1 槽的 `profileHook`、focus、competency 保持模型或目录里的原值，只是不拿去口播。

开场白在现有欢迎句后面加一句。英文是 “We will start with a short introduction.”，中文是「我们先从一段自我介绍开始。」只在第 1 槽为 `INTRODUCTORY` 时加。回答仍落在第 1 槽：开场白期间的话继续按现在的规则丢弃，不入库、不分类。追问、澄清、评分仍对着这句邀请和候选人随后说的话。

计划提示补一句约束：第 1 槽若是开场，问句必须是请对方做自我介绍，不要把简历项目写成已经说过的事。后端覆盖才是生效的那一步。模型那句没通过现有校验时，整份计划仍失败重试，不把固定邀请当成绕过校验的后门。

没勾开场时，开场白和全部槽的问句保持现在的写法。

## 2. 题槽用完之前，先看收尾窗口

`interview.plan.question-count` 现为 4，`duration-ms` 为 900000，也就是 15 分钟。追问最多每槽 2 次，分类提示要求没有缺口就进下一题，所以一场常听到大约 6 句就走完。`TurnProcessor.completeSlot` 在没有下一槽时返回 `ENDING`，编排器马上收尾。收尾窗口要到开场后 13.5 分钟（`durationMs - wrapUpMs`）才打开，而且只会截断，不会补题。题先问完时，倒计时还剩约 10 分钟。

15 分钟和 4 道主问题不再当成两件独立的事。窗口未开时，计划题用完就结束，这场就撑不满。窗口已开时的行为不变：不再发新题，交卷后收尾。

### 改法

初始主问题数不再写死 4。创建会话时按本场时长算一次，写入 `interview_session.question_count` 和计划行。计划生成读这个已经算好的数，不再读配置里的固定 4。

```
初始题数 = max(min-questions, durationMs / question-seconds)
上限     = max(初始题数, durationMs / min-question-seconds)
```

新配置，默认值按 15 分钟一场：

| 键 | 默认 | 15 分钟时 |
|---|---|---|
| `interview.plan.min-questions` | `6` | 至少 6 道 |
| `interview.plan.question-seconds` | `90` | 初始 10 道 |
| `interview.plan.min-question-seconds` | `40` | 最多 22 道 |

`question-count` 从 `InterviewProperties.Plan` 和 `application.yml` 去掉。开场白报出的题数是这次初始题数。续题不回头改已经念过的开场白。

排槽算法不变，只是把原来的 `count` 换成这个初始题数。勾了开场时，第 1 槽仍是自我介绍，其余按现有比例分给行为题和专业题。只勾开场时，除第 1 槽被固定邀请覆盖外，其余槽仍是开场题型。

最后一槽交卷、分类结果是 `ENDING` 时，编排器先看两件事：

| 条件 | 动作 |
|---|---|
| 收尾窗口已打开 | 走现在的收尾，不补题 |
| 当前槽数已经达到上限 | 走现在的收尾 |
| 窗口未开，且还没到上限 | 补 1 道主问题，然后念出来 |

补题在会话串行队列上做，候选人这时已经处于 `THINKING`。用现有计划接口，请求里只放 1 个新槽。题型取 `SlotPlanner.plan(本场勾选, 新槽数)` 的最后一项，focus 和 competency 仍走 `CompetencyCatalog`。校验通过后只插入这一行，不调用会重写整份计划的 `applyPlan`。运行时槽列表换成多了这一槽的新列表，`totalSlots` 加 1，槽号、追问次数、`openGap` 按新槽重置，然后走现在的下一题口播。`QUESTION` 事件带上新的 `totalSlots`，页面进度跟着变。

补题失败、校验失败或 Agent 超时：这一次不重试，直接收尾。不让候选人卡在两题之间。

窗口打开后的提醒、截断和 `pinToAskedSlot` 保持现在的实现。进度分母在收尾时仍收成实际问到的槽数。追问规则不改，不用追问去填时间。点「结束」仍走现在的确认和收尾。

这份约定取代 `issues/wrap-up-2026-12-04.md` 里「`question-count` 仍是 4」和「15 分钟与 4 道主问题互不相关」那两句。窗口本身的提前收题不改。合同 3.2、4.4、4.5 里「默认 4 道、最后一槽完成即结束」改成：初始题数按时长计算；最后一槽完成时，窗口未开且未到上限则续 1 道，否则收尾。

## 3. 上一题的定稿不再写入下一题

页面的 `appendUser` 只是把服务端定稿放进新的一行，没有把两题拼起来。拼接在后端缓冲。

同一题里，`noteFinal` 把每句定稿追加进 `answerSegments`，`takeAnswer` 用空格拼成一条。这是同一题的合并，要保留。串题发生在交卷之后。

编排器和 Azure 各有一个 5000 毫秒的静音。编排器从最后一次 partial 到达起计时，Azure 的 `Speech_SegmentationSilenceTimeoutMs` 到点才发 `recognized`。编排器先到时，`commitAnswer` 拿走 partial 并清空缓冲，然后 `classifyCommitted` 占住会话串行队列。Azure 的定稿只能排在分类后面。分类结束时 `speak` 已经把阶段改成正在念下一题，缓冲又是空的，所以「还有未交卷内容就不许开口」挡不住。`acceptTranscript` 在 `PROMPTING` 和 `COLLECTING` 都会收字，`noteFinal` 再把这句追加进去。下一题的新定稿接在后面，下一次 `takeAnswer` 就把两题拼成一条。

静音代次只让过期的计时回调作废。切到下一题时 `speakOutcome` 不清缓冲。`discardAnswer` 只发生在念第一题之前和开场被打断时。识别器从开场到结束是同一次连续识别。

### 改法

两步都做。只做重合丢弃，partial 抢跑时仍会先把不完整的一句交卷。只做等待定稿，分类期间迟到的同一句仍会写进下一题。

**没有定稿就不交卷。** `commitAnswer` 发现 `answerSegments` 为空、只有 `openPartial` 时，第一次不调用 `takeAnswer`。记下「正在等定稿」，把静音代次加一，再等一个 `silenceMs`。这段等待里若来了定稿，走现在的 `noteFinal`：清掉 partial、追加这一段、重新计时，同一题的后续几段仍按现有 5 秒合并。若这次等待结束仍然只有 partial，就把这段 partial 交卷，避免识别器一直不给定稿时停住。新的 partial 或定稿会取消「正在等定稿」，下一轮静音重新从「先等定稿」开始。

**交卷或丢弃时按段密封。** `takeAnswer` 和 `discardAnswer` 在清空之前，把当时的每一段（含还没落段的 partial）记下来，替换上一轮密封，不跨题累积。`acceptTranscript` 在写入缓冲、发布临时字幕、拨动静音代次之前做判断：

- 与某一段密封文本相同，丢掉。
- 较短的一段被较长的一段包含，并且较短长度至少是较长长度的八成，丢掉。
- 其余文字照现在的路径进入缓冲。

比较前只去掉首尾空白、把连续空白收成一个空格，不改大小写。只共用几个词的新回答不会被丢掉。整句重合的迟到定稿不会重置静音计时，也不会出现在字幕上。

密封比的是刚交卷的各段，不是拼起来的整段。上一题若由两句定稿合成，迟到的往往是最后那一句；只密封整段时，这句对不上八成长度，仍会漏进下一题。

`speakOutcome` 不额外清缓冲。分类期间队列是堵住的，开口前清掉，挡不住开口之后才跑到的定稿；开口后再清，会把已经算作下一题的新回答清掉。识别器不按题重启。

开场被打断时，`discardAnswer` 同样密封被丢弃的那几段。它们的迟到定稿不进入第一题。

## 改动落点

| 层 | 文件 | 改什么 |
|---|---|---|
| 问句 | 新的固定文案常量 | 第 1 槽邀请的中英文本，以及开场白里那句「先做自我介绍」 |
| 计划 | `PlanValidator.apply` | 仅第 1 槽且题型为 `INTRODUCTORY` 时覆盖 `question`、`questionZh` |
| 计划 | `agent/app/prompts/plan.md` | 补上第 1 槽必须是自我介绍邀请。校验失败仍失败 |
| 开场 | `ConversationOrchestrator.buildOpeningText` / `buildOpeningZh` | 第 1 槽是开场题型时追加那一句 |
| 配置 | `InterviewProperties.Plan`、`application.yml` | 去掉 `question-count`。增加 `min-questions`、`question-seconds`、`min-question-seconds` |
| 会话 | `SessionService` 创建会话处 | 按本场 `durationMs` 算初始题数并落库 |
| 计划 | `PlanGenerationService` | 用会话上的题数排槽，不再读固定 4 |
| 续题 | `ConversationOrchestrator` 处理 `ENDING` 的分支 | 窗口未开且未到上限时补 1 槽并念出；否则收尾 |
| 续题 | `PlanService` 新的追加方法，`PlanSlotMapper.insert` | 只插入新槽。不走 `applyPlan` |
| 缓冲 | `SessionRuntime` | 按段密封；区分「先等定稿」和「partial 也可以交卷」 |
| 编排 | `ConversationOrchestrator.acceptTranscript`、`commitAnswer` | 重合文本直接返回；只有 partial 时先再等一个静音 |
| 合同 | `docs/demo-implementation-contract.md` 3.2、4.4、4.5 | 题数公式，以及最后一槽不再无条件结束 |
| 测试 | `PlanValidatorTest`、`SessionApiTest`、`TestProperties` | 第 1 槽被覆盖；题数期望从 4 改为公式结果。`Plan` 记录的构造处一并改 |
| 测试 | 编排器、`SessionRuntimeTest` | 见验收 |

`InterviewProperties.Plan` 是记录类型。去掉 `questionCount`、加上三个新字段后，`TestProperties.defaults` 和所有 `new Plan(...)` 一起改。

## 明确不动

- 侧栏自我介绍提纲和题目答案。它们不参与口播
- 没勾开场时的开场白和问句
- 第 2 槽及以后的模型问句，包括只勾开场时的其余开场槽
- 追问上限、缺口和 `quote` 校验。续题不是追问
- 收尾窗口打开之后的提醒、截断、`pinToAskedSlot`、收尾句和报告状态
- 点「结束」的确认框
- 同一题内、静音未满时把多段定稿合成一条
- 静音代次只作废过期计时回调
- 识别器不按题重启，B1 / B2 的断句配置不改
- 前端字幕拼接。服务端不再把两题合成一条，页面就不用改
- 开场白已经念出的初始题数。续题只让进度分母增加

## 验收

1. 勾了开场：开场白含「先做自我介绍」。第 1 槽口播和字幕是固定邀请，不出现简历里的项目名。这轮回答记在第 1 槽，之后可以追问。
2. 没勾开场：开场白和第一题与现在相同，不出现那段邀请。
3. 只勾开场：只有第 1 槽是固定邀请。后面的开场槽仍是模型写的问句。
4. 15 分钟、答案短、计划中的 10 道在 13.5 分钟前问完：出现第 11 题的文字和音频，进度分母增加，不收尾。
5. 同一情况下补题的 Agent 失败：收尾句照常，报告仍生成。
6. 槽数已到 22，或收尾窗口已经打开：不再补题，交卷后收尾。窗口里正在听、正在念、开场还没念第一题的现有用例仍成立。
7. 同一题两段定稿相隔不到 `silenceMs`：仍合成一条，只分类一次。
8. 只有 partial、静音到期后定稿才到：定稿留在这一题，不出现在下一题的定稿里。
9. 定稿一直不来：再等一个 `silenceMs` 后按 partial 交卷，面试能进入下一题或收尾。
10. 交卷后到达的文本与刚交卷的某一段相同，或达到八成包含：不出现在字幕，不进下一题的缓冲。
11. 下一题是一句新的回答：只包含这句。开场被打断后丢掉的那句，不进入第一题。
