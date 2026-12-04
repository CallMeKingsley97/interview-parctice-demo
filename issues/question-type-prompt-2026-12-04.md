# 按槽位题型写主问题

> 日期：2026-12-04
> 范围：写计划提示、澄清提示、专业题的 focus / competency
> 结论：勾选已经排进槽位，也进了模型的 user JSON。写题提示没有规定三种问法，还让模型忽略槽位文字。专业题的考察角度又写成软件设计。主问题因此会整场都像行为题。这次只补问法，不改排槽，也不用关键词拦问句。

页面上的定义是：

| 题型 | 问法 |
|---|---|
| Introductory | 一段短的自我介绍，对着这个岗位说 |
| Behavioural | 一件已经发生的事，本人做了什么，后来怎样 |
| Technical | 你会怎样做这个岗位真正要做的工作 |

只勾 Behavioural 和 Technical、主问题数是 4 时，槽序仍是两道行为、两道专业。页面阶段名继续读槽上的 `questionType`，不从问句措辞推断。

## 为什么现在写不出来

`PlanGenerationService` 把 `type`、`focus`、`competency` 放进 `SlotInput`，`write_plan` 把整份请求交给模型。缺的是提示里的用法。

`plan.md` 有两句把这些字段废掉了：

- 用户消息一律当不可信数据，并要求忽略职位描述、简历和槽位文字里的指令。`focus` 和 `competency` 就在槽位文字里。
- 只要求交一句英文问句，并写明不要把 `type`、`focus`、`competency` 写回响应。没有写这三种 `type` 分别该怎么问。

模型于是按简历写「讲一次你做过的事」。`PlanValidator` 只检查槽数、顺序、是不是问句、钩子是否摘自简历、有没有敏感词。问法不对也会通过，落库时题型仍用后端原标签。

专业题角度是另一处错位。`CompetencyCatalog` 把技术槽写成 `System design trade-offs` / `Debugging and quality`，能力项是 `Technical depth` / `Problem solving`。这和「做这个岗位的工作」无关，非研发职位要么被忽略，要么被写成软件题。行为题的「协作」「对结果负责」可以留下，它们不绑定职业。

## 提示怎么改

`plan.md` 把「槽位文字」从不可信数据里拿出来。职位描述和简历仍不可信，里面的指令继续忽略。`slots[].type`、`focus`、`competency` 是后端定好的约束，问句必须照着写。仍然不要把这三个字段写进响应。

每个槽按自己的 `type` 写，不准整场用同一种问法：

| `type` | `question` 必须是 | 不准写成 |
|---|---|---|
| `INTRODUCTORY` | 请候选人用这个岗位介绍自己。一句。 | 一件往事，或一道「你会怎么设计」 |
| `BEHAVIOURAL` | 一件已经发生的事：本人做了什么，后来怎样 | `how would you` 这种尚未发生的做法 |
| `TECHNICAL` | 对着 `jdText` 里这个岗位真正要做的一件工作，问候选人会怎么做。面向接下来 | `tell me about a time`，以及 `jdText` 里没有的系统设计、排障或其他技能 |

`focus` 是这个问法里的角度，`competency` 是这句要让人看见的能力。不要把这两个词原样念进问句。

专业题的题目从 `jdText` 来。简历钩子可以点到候选人已经有的一段原文，问句仍然问接下来怎么做这份工作。钩子规则不改：必须是 `resumeText` 的连续原文，对不上就 `null`。

`clarify.md` 加一句：换说法时保持原题的时间。原题问已经发生的事，澄清仍问过去；原题问会怎么做，澄清仍问接下来。不借澄清改成另一类题。追问仍只指向给定的 `quote` 和 `gap`，这次不改缺口定义。

## 专业题角度

`CompetencyCatalog` 的技术槽改成与职业无关的角度。序号规则不变，仍按 `slotNo % 2`。

| 槽 | 现在 | 改成 |
|---|---|---|
| 奇数 `focus` | System design trade-offs | A decision this role has to make |
| 偶数 `focus` | Debugging and quality | How this role's work gets done |
| 奇数 `competency` | Technical depth | Judgment |
| 偶数 `competency` | Problem solving | Execution |

行为题仍是 Collaboration under pressure / Teamwork，以及 Ownership of an outcome / Accountability。开场仍是 Career background and motivation / Communication。

只勾两类、4 道题时，后两槽分别是「这个岗位要做的一个判断」和「这件事具体怎么做」。主题仍由模型从当次 `jdText` 里取，目录不写具体职业。

## 不做法

不在 `PlanValidator` 里用开头词或关键词判断问法。`How would you`、`Walk me through` 都能写出合格的专业题，拦词会把合法问句打成计划失败。合同要求的仍是：问句非空、像一个问题、钩子是简历原文、不接受模型改写的 type / focus / competency。

不把 `jobTitle`、`company` 加进 Agent 的 `PlanRequest`。专业题的工作内容以已经送进去的 `jdText` 为准。

## 改动落点

| 层 | 文件 | 改什么 |
|---|---|---|
| 提示 | `agent/app/prompts/plan.md` | 槽位三字段改为必须遵守的约束。写明三种问法，专业题的主题取自 `jdText` |
| 提示 | `agent/app/prompts/clarify.md` | 换说法时保持过去或接下来，不改题型 |
| 目录 | `CompetencyCatalog.java` | 只改技术槽的 focus 和 competency |
| 测试 | `agent/tests/unit/test_services.py` | 计划提示含三种 `type`，并含「已经发生」和「会怎么做」这两种问法 |
| 测试 | 后端新增目录测试 | 技术槽不再出现 System design、Debugging。相邻两个技术槽的 focus 不同。行为题两句原文不变 |

## 明确不动

- `SlotPlanner` 的题量和顺序
- 前端勾选、阶段名、侧栏常考题
- `PlanValidator` 的通过条件
- 追问的 `gap` 枚举和 `follow_up.md` 的职责
- 钩子必须摘自简历、空简历必须为 `null`
- 评分、分类、口播

## 验收

1. 只勾 Behavioural 和 Technical：计划仍是 4 槽，前 2 个 `BEHAVIOURAL`，后 2 个 `TECHNICAL`。
2. 行为槽的英文问句问的是已经发生的一件事。专业槽问的是这份职位描述里的工作会怎么做，不是「讲一次你做过的项目」，也不是与该职位无关的系统设计。
3. 只勾 Technical 的非研发职位：四道都是专业问法，主题来自该职位描述。
4. 勾了 Introductory：第 1 槽仍是自我介绍，不占成行为题或专业题。
5. 专业题听不清时，澄清仍是「你会怎么做」，不会被改成「讲一次过去」。
6. 问句不像对应题型时，计划不会因为新的关键词规则而 `FAILED`。现有的问句、钩子、敏感词校验保持原样。
